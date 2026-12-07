package com.gatcha.log.data.vm

import com.gatcha.log.data.GatchaRepository
import com.gatcha.log.data.HoyoGachaFailure
import com.gatcha.log.data.HoyoGachaLogic
import com.gatcha.log.data.HoyoGachaState
import com.gatcha.log.data.HoyolabConfig
import com.gatcha.log.data.api.HoyolabApi
import com.gatcha.log.data.api.HoyolabApi.GachaFetch
import com.gatcha.log.json.JSONObject
import com.gatcha.log.util.currentTimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * HoYoLAB 뽑기 기록(스타레일 도약 · 젠레스 변조) — 뷰모델에서 떼어 낸 덩어리([CombatClearsController] 와 같은 꼴).
 *
 * 전용 페이지에서 **지금 고른 게임만** 받는다. 화면은 기기 캐시부터 그리고, 게임마다 30분 안이면 다시 받지 않는다.
 * 한 게임의 요청이 전부 성공했을 때만 그 게임 캐시를 통째로 갈아끼운다 — 실패하면 이전 값이 그대로 남는다.
 *
 * @param onError 이미 그린 값이 있는데 실패했을 때 띄울 토스트(VM 의 오류 토스트).
 * @param fetch 한 게임치 조회 — 테스트에서만 갈아끼운다. prev 는 같은 UID 의 직전 캐시 raw(직접 새로고침이면 null — 전부 다시 받는다),
 *   onPartial 은 중간 raw 를 받아 먼저 그린다(젠레스만 부른다).
 * @param work 화면 값 계산 · 캐시 읽기를 돌릴 곳(메인 밖, 쓰기는 원 디스패처) — 테스트에서만 갈아끼운다.
 */
internal class HoyoGachaController(
    private val scope: CoroutineScope,
    private val repo: () -> GatchaRepository,
    private val hoyolab: () -> HoyolabConfig,
    private val onError: (String) -> Unit,
    private val fetch: suspend (
        game: String, webCookie: String, uid: String, prev: JSONObject?, onPartial: (suspend (JSONObject) -> Unit)?,
    ) -> GachaFetch = { game, cookie, uid, prev, onPartial ->
        withContext(Dispatchers.IO) {
            if (game == "zzz") HoyolabApi.fetchZzzGachaRecord(cookie, uid, prev, onPartial) else HoyolabApi.fetchHsrGachaRecord(cookie, uid)
        }
    },
    private val work: CoroutineContext = Dispatchers.Default,
) {
    private val _states = MutableStateFlow<Map<String, HoyoGachaState>>(emptyMap())
    val states: StateFlow<Map<String, HoyoGachaState>> = _states.asStateFlow()

    private val jobs = mutableMapOf<String, Job>()
    /** 게임별 메모리 상태(받은 시각 포함) · 도는 조회가 어느 UID 것인가 — 같은 계정에서 UID 만 바뀌어도 옛 값을 버린다. */
    private val stateUid = mutableMapOf<String, String>()
    /** 한 번에 한 게임만 — 게임을 빠르게 바꿔도 스타레일 · 젠레스 조회가 겹쳐 나가지 않게(같은 호스트 레이트리밋). */
    private val gate = Mutex()

    private fun update(game: String, f: (HoyoGachaState) -> HoyoGachaState) =
        _states.update { it + (game to f(it[game] ?: HoyoGachaState())) }

    /** [game](hsr · zzz) 기록을 받는다. 받는 중이면 무시, [force] 가 아니면 30분 안엔 건너뛴다. */
    fun refresh(game: String, force: Boolean) {
        val cfg = hoyolab()
        val uid = cfg.uidByGame[game].orEmpty()
        if (!cfg.isLinked || uid.isBlank() || game !in HoyoGachaLogic.games(cfg)) return
        bindUid(game, uid)
        // 받는 중이면 무시 — UID 가 바뀌었으면 bindUid 가 옛 조회를 이미 끊어 여기서 막히지 않는다.
        if (jobs[game]?.isActive == true) return
        if (_states.value[game]?.view == null) seedFromDisk(game, uid)
        val now = currentTimeMillis()
        if (!force && _states.value[game]?.view != null && now - (_states.value[game]?.fetchedAt ?: 0L) < FRESH_MS) return
        // 이메일 로그인 쿠키가 없으면 요청하지 않는다 — 화면이 「다시 연동」을 보여 준다.
        // 값이 있으면 화면이 본문을 그리므로, 직접 누른 새로고침이면 토스트로 사유를 알린다(무반응 방지).
        if (cfg.webCookie.isBlank()) {
            val hadView = _states.value[game]?.view != null
            update(game) { it.copy(failure = HoyoGachaFailure.RELINK) }
            if (force && hadView) onError(HoyoGachaLogic.RELINK_MESSAGE)
            return
        }
        val startRepo = repo()
        update(game) { it.copy(loading = true) }
        // 첫 진입(메모리에 값 없음)만 중간 결과를 먼저 그린다 — 저장 · 받은 시각은 최종 성공 때만.
        val firstView = _states.value[game]?.view == null
        jobs[game] = scope.launch {
            try {
                // 그사이 계정이나 UID 가 바뀌었으면 버린다 — 옛 계정 기록을 새 계정 화면 · 저장소에 싣지 않는다.
                fun stale() = repo() !== startRepo || hoyolab().ltuid != cfg.ltuid || hoyolab().uidByGame[game] != uid
                val home = coroutineContext[ContinuationInterceptor] ?: EmptyCoroutineContext
                val onPartial: (suspend (JSONObject) -> Unit)? = if (!firstView) null else { partial ->
                    val v = runCatching { HoyoGachaLogic.view(game, partial) }.getOrNull()
                    if (v != null) withContext(home) {
                        if (!stale() && _states.value[game]?.view == null) update(game) { it.copy(view = v) }
                    }
                }
                // 직전 캐시는 젠레스만 쓴다(지난 버전 증분 조회).
                val prev = if (force || game != "zzz") null else withContext(work) {
                    HoyoGachaLogic.cacheRaw(runCatching { startRepo.loadHoyoGacha(game) }.getOrNull(), uid)?.second
                }
                val res = gate.withLock { fetch(game, cfg.webCookie, uid, prev, onPartial) }
                val raw = res.raw
                val view = raw?.let { withContext(work) { runCatching { HoyoGachaLogic.view(game, it) }.getOrNull() } }
                if (stale() || !isActive) return@launch
                if (raw != null && view != null) {
                    val at = currentTimeMillis()
                    update(game) { it.copy(view = view, failure = null, fetchedAt = at) }
                    // 저장은 원 디스패처에서 가드 직후 바로 — 연동 해제(clearHoyoGacha)와 겹치지 않는다.
                    runCatching { startRepo.saveHoyoGacha(game, HoyoGachaLogic.cacheEntry(uid, at, raw)) }
                } else {
                    val failure = res.failure ?: HoyoGachaFailure.FAILED
                    val hadView = _states.value[game]?.view != null
                    update(game) { it.copy(failure = failure) }
                    // 값이 있으면 화면은 그대로 두고 토스트만. 값이 없으면 상태 화면이 사유를 보여 준다(요청 과다만 토스트도).
                    when {
                        failure == HoyoGachaFailure.RATE_LIMITED -> onError(HoyoGachaLogic.RATE_LIMIT_MESSAGE)
                        !hadView -> Unit
                        failure == HoyoGachaFailure.RELINK -> onError(HoyoGachaLogic.RELINK_MESSAGE)
                        else -> onError(HoyoGachaLogic.FAILED_MESSAGE)
                    }
                }
            } finally {
                // reset 으로 끊긴 조회는 비운 상태를 다시 만들지 않는다.
                if (jobs[game] === coroutineContext[Job]) {
                    jobs.remove(game)
                    update(game) { it.copy(loading = false) }
                }
            }
        }
    }

    /**
     * 페이지 첫 프레임 전에 부른다 — 기기 캐시가 있는 게임은 스켈레톤 없이 바로 본문을 그린다.
     * 조회는 하지 않는다(그건 [refresh]). 이미 값이 있으면 그대로 둔다.
     */
    fun seed() {
        val cfg = hoyolab()
        for (game in HoyoGachaLogic.games(cfg)) {
            val uid = cfg.uidByGame[game].orEmpty()
            bindUid(game, uid)
            if (_states.value[game]?.view == null) seedFromDisk(game, uid)
        }
    }

    /** [game] 의 메모리 상태를 [uid] 것으로 묶는다 — 다른 UID 것이면 상태 · 신선도 · 도는 조회를 버린다. */
    private fun bindUid(game: String, uid: String) {
        if (stateUid[game] == uid) return
        stateUid[game] = uid
        jobs.remove(game)?.cancel()
        _states.update { it - game }
    }

    /** 기기 캐시로 먼저 채운다 — 형식이 다르거나 다른 UID 것이거나 깨졌으면 버린다. */
    private fun seedFromDisk(game: String, uid: String) {
        val (at, raw) = HoyoGachaLogic.cacheRaw(runCatching { repo().loadHoyoGacha(game) }.getOrNull(), uid) ?: return
        val view = runCatching { HoyoGachaLogic.view(game, raw) }.getOrNull() ?: return
        update(game) { it.copy(view = view, fetchedAt = at) }
    }

    /** 계정 전환 · 연동 해제 — 도는 조회를 끊고 비운다(다른 사람 것이 된다). */
    fun reset() {
        val running = jobs.values.toList()
        jobs.clear()
        running.forEach { it.cancel() }
        _states.value = emptyMap()
        stateUid.clear()
    }

    private companion object {
        /** 신선도 — 엔드콘텐츠 클리어 편성(COMBAT_CLEAR_FRESH_MS)과 같은 30분. */
        const val FRESH_MS = 30L * 60 * 1000
    }
}
