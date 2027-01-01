package com.gatcha.log.data

import com.gatcha.log.util.randomUuid

import com.gatcha.log.data.api.EnkaResult
import com.gatcha.log.data.api.NewsItem
import com.gatcha.log.data.api.NewsSource
import com.gatcha.log.json.JSONArray
import com.gatcha.log.json.JSONObject
import com.gatcha.log.storage.InMemoryKvStore
import com.gatcha.log.storage.InMemorySecureStore
import com.gatcha.log.storage.KeyValueStore
import com.gatcha.log.storage.KvStore
import com.gatcha.log.storage.SecureKeyValueStore
import com.gatcha.log.storage.SecureStore
import com.gatcha.log.storage.asKvStore
import com.gatcha.log.storage.asSecureStore
import com.gatcha.log.ui.theme.AccentPalette
import com.gatcha.log.ui.theme.DEFAULT_ACCENT_INDEX
import com.gatcha.log.ui.theme.migrateAccentIndex
import com.gatcha.log.util.currentTimeMillis
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Enka 프로필 결과 디스크 캐시 엔트리 — 타임스탬프 + 직렬화된 결과. */
@Serializable
private data class EnkaCacheEntry(val ts: Long, val result: EnkaResult)

/**
 * 계정 id → 저장소 파일명 정규화. 함수 안에서 컴파일하면 repo 생성마다(= 앱 시작·계정 전환·
 * 백그라운드 워커마다) 패턴 파싱을 다시 한다 — 정규식은 매칭보다 컴파일이 비싸다.
 */
private val SAFE_ID_RE = Regex("[^A-Za-z0-9]")

/**
 * 로컬 영속성 저장소 — :app 의 GatchaRepository 를 KMP 로 이식.
 * SharedPreferences → KeyValueStore, EncryptedSharedPreferences → SecureKeyValueStore(iOS Keychain).
 * 저장 키·JSON 직렬화 형식은 :app 과 완전히 동일 (클라우드 스냅샷 상호 호환).
 *
 * [accountId] 별로 별도 저장소 파일을 사용해 계정마다 데이터가 완전히 분리된다.
 */
class GatchaRepository(
    accountId: String = "guest",
    /**
     * 저장소 생성자. 기본값은 플랫폼 구현([KeyValueStore])이고, **테스트에서만** 인메모리로 갈아끼운다.
     * 이 이음매가 없으면 Android actual 이 `AppContext` 전역을 읽어 호스트 테스트에서 repo 를
     * 만들 수조차 없다 — 스냅샷 바이트 동일성 같은 핵심 불변식이 무검증으로 남는다.
     */
    storeFactory: (String) -> KvStore = { KeyValueStore(it).asKvStore() },
    secureFactory: (String) -> SecureStore = { SecureKeyValueStore(it).asSecureStore() },
) {

    private val safeId = accountId.ifBlank { "guest" }.replace(SAFE_ID_RE, "_")
    private val prefs: KvStore = storeFactory("gatcha_log_$safeId")

    /**
     * 인증 토큰 전용 암호화 저장소 (Android Keystore / iOS Keychain).
     * 평문 [prefs] 와 분리해 토큰만 암호화 보관하며, 스냅샷(클라우드/백업)에는 절대 포함하지 않는다.
     */
    private val securePrefs: SecureStore by lazy { secureFactory("gatcha_sec_$safeId") }

    init { migrateLegacyTokens() }

    /** 데이터가 저장될 때마다 호출(클라우드 동기화 트리거용). 스냅샷 import 시에는 호출되지 않는다. */
    var onChange: (() -> Unit)? = null
    private fun changed() = onChange?.invoke()

    // ---------------------------------------------------------------- 키별 수정 시각(동기화 병합용)
    /**
     * 스냅샷 키마다 **이 기기에서 마지막으로 고친 시각**. 두 기기의 스냅샷을 합칠 때 통째로 덮어쓰는
     * 키(예산 · 천장 · 프로필 …)는 이 시각이 늦은 쪽이 이긴다. 예전엔 push 가 원격을 읽지 않고
     * 통째로 set 해서, 다른 기기가 방금 바꾼 예산이 이 기기의 옛 값으로 되돌아갔다.
     * 시각을 모르는(0) 옛 스냅샷끼리는 예전처럼 들어오는 쪽이 이긴다.
     */
    private fun loadMeta(): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_META, null) ?: return mutableMapOf()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return mutableMapOf()
        return buildMap { o.keys().forEach { k -> put(k, o.optLong(k, 0L)) } }.toMutableMap()
    }

    private fun saveMeta(meta: Map<String, Long>) {
        val o = JSONObject()
        meta.forEach { (k, v) -> o.put(k, v) }
        prefs.putString(KEY_META, o.toString())
    }

    /** [key] 를 지금 고쳤다고 적는다. 같은 밀리초에 두 번 고쳐도 순서가 서도록 단조 증가시킨다. */
    private fun stamp(key: String) {
        val meta = loadMeta()
        meta[key] = maxOf(currentTimeMillis(), (meta[key] ?: 0L) + 1)
        saveMeta(meta)
    }

    // ---------------------------------------------------------------- 지출
    fun loadSpendings(): List<Spending> {
        val raw = prefs.getString(KEY_SPENDINGS, null) ?: return emptyList()
        // **한 건씩** 읽는다 — 예전엔 목록 전체를 한 번에 감싸서, 깨진 기록 하나에 전체가 빈 목록으로
        // 읽혔고 그 상태로 지출을 추가하면 저장된 원본을 덮어썼다(2026-09-28 점검).
        val arr = runCatching { JSONArray(raw) }.getOrElse {
            // 배열 자체가 깨졌다 — 원본을 백업 키에 남겨 복구할 길을 둔다(이후 저장이 원본을 덮어도 남는다).
            if (prefs.getString(KEY_SPENDINGS_CORRUPT, null) == null) prefs.putString(KEY_SPENDINGS_CORRUPT, raw)
            return emptyList()
        }
        return (0 until arr.length()).mapNotNull { i ->
            runCatching { arr.getJSONObject(i).toSpending() }.getOrNull()
        }
    }

    /** [notify]=false 면 동기화 예약을 호출부가 직접 한다(백그라운드 스레드에서 저장할 때 — VM persistSpendings). */
    fun saveSpendings(list: List<Spending>, notify: Boolean = true) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.putString(KEY_SPENDINGS, arr.toString())
        if (notify) changed()
    }

    private fun Spending.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("gameName", gameName)
        put("amount", amount)
        put("dateMillis", dateMillis)
        put("paymentMethod", paymentMethod)
        put("chargePlatform", chargePlatform)
        put("itemName", itemName)
        put("memo", memo)
        // gameColor 는 gameName 으로 항상 재계산 가능 → 저장 안 함(용량 절감, 로드 시 복원)
        put("tags", JSONArray(tags))
        if (updatedAt > 0) put("updatedAt", updatedAt)
    }

    private fun JSONObject.toSpending(): Spending {
        val tagsArr = optJSONArray("tags") ?: JSONArray()
        val tags = (0 until tagsArr.length()).map { tagsArr.getString(it) }
        val gameName = optString("gameName", "원신")
        val color = if (has("gameColor")) (getInt("gameColor").toLong() and 0xFFFFFFFFL) else GameData.colorFor(gameName)
        return Spending(
            // id 없는 기록은 새 id 를 준다 — 빈 id 끼리는 병합 · 수정 · 삭제에서 하나로 뭉쳤다.
            id = optString("id").ifBlank { randomUuid() },
            gameName = gameName,
            amount = optLong("amount", 0L),
            dateMillis = optLong("dateMillis", currentTimeMillis()),
            // 레거시 정규화: 신용/체크카드 → 카드. 옛 결제수단의 구글플레이/앱스토어는
            // 의미상 '충전 플랫폼'이므로 paymentMethod 는 카드로 두고 chargePlatform 으로 이동.
            paymentMethod = optString("paymentMethod", "카드").let { m ->
                when (m) {
                    "신용카드", "체크카드", "구글 플레이", "앱스토어" -> "카드"
                    else -> m
                }
            },
            // 충전 플랫폼은 선택 항목 → 모르면 빈 값 유지. 옛 스토어 결제만 플랫폼으로 이동.
            chargePlatform = optString("chargePlatform", "").ifBlank {
                when (optString("paymentMethod", "")) {
                    "구글 플레이" -> "구글플레이스토어"
                    "앱스토어" -> "앱스토어"
                    else -> ""
                }
            },
            itemName = optString("itemName", ""),
            memo = optString("memo", ""),
            tags = tags,
            gameColor = color,
            updatedAt = optLong("updatedAt", 0L),
        )
    }

    // ---------------------------------------------------------------- 예산
    fun loadBudget(): Long = prefs.getLong(KEY_BUDGET, 0L) // 0 = 미설정(사용자가 지정해야 함)
    fun saveBudget(value: Long) { prefs.putLong(KEY_BUDGET, value); stamp(KEY_BUDGET); changed() }

    /** 월 예산을 마지막으로 정한 시각(수정 시각 표시). 모르면 0 — 절약 챌린지가 예산 배지를 어느 달부터 셀지에 쓴다. */
    fun budgetSetAt(): Long = loadMeta()[KEY_BUDGET] ?: 0L

    /** 게임별 월 한도(gameKey → 금액). 한도 없는 게임은 키 자체가 없음. 전체 예산[loadBudget]과 별개. */
    fun loadGameBudgets(): Map<String, Long> {
        val raw = prefs.getString(KEY_BUDGET_GAMES, null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            buildMap { o.keys().forEach { k -> o.optLong(k, 0L).takeIf { it > 0 }?.let { put(k, it) } } }
        }.getOrDefault(emptyMap())
    }

    fun saveGameBudgets(map: Map<String, Long>) {
        val o = JSONObject()
        map.forEach { (k, v) -> if (v > 0) o.put(k, v) }
        prefs.putString(KEY_BUDGET_GAMES, o.toString())
        stamp(KEY_BUDGET_GAMES)
        changed()
    }

    // ---------------------------------------------------------------- 내 게임
    /**
     * 내 게임 — 온보딩 ②와 설정 ▸ 내 게임이 같이 쓰는 값(게임 key 집합). **계정에 딸려 기기 간 동기화**된다.
     * 비어 있으면 전부로 본다. 지출 입력 게임 순서와 출석 집계에만 쓰고, 기록 자체는 거르지 않는다.
     */
    fun loadMyGames(): Set<String> =
        prefs.getString(KEY_MY_GAMES, "").orEmpty().split(',').filter { it.isNotBlank() }.toSet()

    fun saveMyGames(keys: Set<String>) {
        prefs.putString(KEY_MY_GAMES, keys.joinToString(","))
        stamp(KEY_MY_GAMES)
        changed()
    }

    // ---------------------------------------------------------------- 프로필
    fun loadProfile(): UserProfile = UserProfile(
        name = prefs.getString(KEY_PROFILE_NAME, "게스트") ?: "게스트",
        email = prefs.getString(KEY_PROFILE_EMAIL, "") ?: "",
    )

    fun saveProfile(profile: UserProfile) {
        prefs.putString(KEY_PROFILE_NAME, profile.name)
        prefs.putString(KEY_PROFILE_EMAIL, profile.email)
        stamp(KEY_PROFILE_NAME)   // 이름 · 이메일은 한 묶음으로 병합한다
        changed()
    }

    // ---------------------------------------------------------------- HoYoLAB
    // 토큰(ltuid/ltoken/cookieToken/webCookie)은 암호화 저장소[securePrefs]에, UID 는 평문 [prefs]에 둔다.
    // 토큰은 스냅샷(클라우드/백업)에 포함되지 않으므로 기기 밖으로 나가지 않는다.
    /**
     * [loadHoyolab] 결과 캐시.
     *
     * 토큰 4개가 보안 저장소(iOS Keychain / Android EncryptedSharedPreferences)에 있는데,
     * Keychain 읽기는 건당 securityd IPC 라 싸지 않다. loadAll 한 번이 4회를 왕복하고
     * 당겨서 새로고침이면 계정 승계까지 얽혀 20회를 넘기기도 했다.
     * 이 저장소 인스턴스는 계정마다 새로 만들어지므로(계정 전환 = 새 인스턴스) 인스턴스 캐시로 충분하다.
     */
    private var hoyolabCache: HoyolabConfig? = null

    fun loadHoyolab(): HoyolabConfig = hoyolabCache ?: HoyolabConfig(
        ltuid = securePrefs.getString(KEY_HOYO_LTUID, "") ?: "",
        ltoken = securePrefs.getString(KEY_HOYO_LTOKEN, "") ?: "",
        genshinUid = prefs.getString(KEY_HOYO_GI, "") ?: "",
        hsrUid = prefs.getString(KEY_HOYO_HSR, "") ?: "",
        zzzUid = prefs.getString(KEY_HOYO_ZZZ, "") ?: "",
        cookieToken = securePrefs.getString(KEY_HOYO_COOKIETOKEN, "") ?: "",
        webCookie = securePrefs.getString(KEY_HOYO_WEBCOOKIE, "") ?: "",
    ).also { hoyolabCache = it }

    /**
     * @return 토큰이 암호화 저장소에 실제로 들어갔는지. false 면 보안 저장소를 못 써서
     * **토큰이 저장되지 않았다**(평문 폴백 없음) — 호출부는 [secureStorageError] 를 사용자에게 알려야 한다.
     */
    fun saveHoyolab(config: HoyolabConfig): Boolean {
        val tokens = listOf(
            KEY_HOYO_LTUID to config.ltuid,
            KEY_HOYO_LTOKEN to config.ltoken,
            KEY_HOYO_COOKIETOKEN to config.cookieToken,
            KEY_HOYO_WEBCOOKIE to config.webCookie,
        )
        val hasToken = tokens.any { (_, v) -> v.isNotBlank() }
        val secureOk = tokens.map { (k, v) -> securePrefs.putString(k, v) }.all { it }

        prefs.putString(KEY_HOYO_GI, config.genshinUid)
        prefs.putString(KEY_HOYO_HSR, config.hsrUid)
        prefs.putString(KEY_HOYO_ZZZ, config.zzzUid)
        stamp(KEY_HOYO_GI)   // 게임 UID 셋은 한 묶음
        hoyolabCache = if (secureOk) config else null   // 저장 실패 시엔 캐시하지 않고 다음에 다시 읽는다
        changed()
        return !hasToken || secureOk
    }

    /** 보안 저장소(EncryptedSharedPreferences/Keychain)를 못 쓰는 사유. 정상이면 null. */
    val secureStorageError: String? get() = securePrefs.lastError

    /** 평문 prefs 에 남아있던 기존 토큰을 최초 1회 암호화 저장소로 이전하고 평문 키는 삭제한다. */
    private fun migrateLegacyTokens() {
        val legacyKeys = listOf(KEY_HOYO_LTUID, KEY_HOYO_LTOKEN, KEY_HOYO_COOKIETOKEN, KEY_HOYO_WEBCOOKIE)
        if (legacyKeys.none { prefs.contains(it) }) return
        // 암호화 저장에 실패하면 평문 키를 지우지 않는다 — 지우면 토큰이 통째로 증발한다.
        val moved = legacyKeys.all { k ->
            val v = prefs.getString(k, null) ?: return@all true
            securePrefs.putString(k, v)
        }
        if (moved) legacyKeys.forEach { prefs.remove(it) }
    }

    // ---------------------------------------------------------------- 테마 강조색
    /**
     * 저장된 강조색 인덱스. 팔레트가 바뀐 버전에서 처음 읽을 때 **한 번만** 새 슬롯으로 옮긴다.
     *
     * 27.50.0 에서 팔레트를 색조 균등 10색으로 교체했다(`AccentPalette` 문서 참고).
     * 인덱스가 가리키는 색이 통째로 달라지므로, 옛 값을 그대로 쓰면 민트를 고른 사람이
     * 초록을 받는다. [migrateAccentIndex] 로 **색조가 가장 가까운 슬롯**으로 옮긴다.
     *
     * [KEY_ACCENT_VER] 로 이미 옮겼는지를 가른다 — 이 플래그가 없으면 앱을 켤 때마다
     * 변환이 다시 돌아 색이 계속 밀린다(틸 → 머스터드 → …).
     */
    fun loadAccentIndex(): Int {
        val saved = prefs.getInt(KEY_ACCENT, UNSET_ACCENT)
        if (prefs.getInt(KEY_ACCENT_VER, 0) >= ACCENT_PALETTE_VER) {
            return if (saved in AccentPalette.indices) saved else DEFAULT_ACCENT_INDEX
        }
        // 고른 적이 없으면(신규·초기화) 마이그레이션 대상이 아니라 그냥 기본값이다.
        val next = if (saved == UNSET_ACCENT) DEFAULT_ACCENT_INDEX else migrateAccentIndex(saved)
        prefs.putInt(KEY_ACCENT, next)
        prefs.putInt(KEY_ACCENT_VER, ACCENT_PALETTE_VER)
        return next
    }

    fun saveAccentIndex(index: Int) {
        prefs.putInt(KEY_ACCENT, index)
        // 사용자가 직접 고른 값은 새 팔레트 기준이므로 버전을 올려 둔다(다시 변환되면 안 된다).
        prefs.putInt(KEY_ACCENT_VER, ACCENT_PALETTE_VER)
        stamp(KEY_ACCENT)
        changed()
    }

    // 홈 카드 구성(표시·순서)은 27.43.0 에서 제거했다 — 27.32.0 홈 대시보드 개편(`9779244`) 때
    // 양 플랫폼 렌더 루프가 사라져 저장만 되고 화면엔 반영되지 않는 상태였다.
    // KEY_HOME_CARDS 는 **스냅샷 통과용으로만** 남긴다(구버전 앱과 클라우드 공존).

    // ---------------------------------------------------------------- Enka 프로필 UID (게임별)
    fun loadEnkaGiUid(): String = prefs.getString(KEY_ENKA_GI, "") ?: ""
    fun loadEnkaHsrUid(): String = prefs.getString(KEY_ENKA_HSR, "") ?: ""
    fun saveEnkaUids(gi: String, hsr: String) {
        prefs.putString(KEY_ENKA_GI, gi)
        prefs.putString(KEY_ENKA_HSR, hsr)
        stamp(KEY_ENKA_GI)
        changed()
    }

    // ---------------------------------------------------------------- Enka 프로필 결과 디스크 캐시
    // 앱 재시작 시 '내 캐릭터'를 즉시 표시(stale-while-revalidate)하기 위한 로컬 전용 캐시.
    // 클라우드 스냅샷 비포함 · changed() 호출 안 함.
    private val enkaJson = Json { ignoreUnknownKeys = true }

    /** "game:uid" → (타임스탬프, 결과). [maxAgeMs] 보다 오래된 항목은 제외. */
    fun loadEnkaCache(maxAgeMs: Long): Map<String, Pair<Long, EnkaResult>> {
        val raw = prefs.getString(KEY_ENKA_CACHE, null) ?: return emptyMap()
        return runCatching {
            val now = currentTimeMillis()
            enkaJson.decodeFromString<Map<String, EnkaCacheEntry>>(raw)
                .filterValues { now - it.ts < maxAgeMs }
                .mapValues { it.value.ts to it.value.result }
        }.getOrDefault(emptyMap())
    }

    fun saveEnkaCache(cache: Map<String, Pair<Long, EnkaResult>>) {
        val map = cache.mapValues { EnkaCacheEntry(it.value.first, it.value.second) }
        runCatching { prefs.putString(KEY_ENKA_CACHE, enkaJson.encodeToString(map)) }
    }

    // ---------------------------------------------------------------- 출석 (dayKey -> set<gameKey>)
    fun loadAttendance(): Map<String, Set<String>> {
        val raw = prefs.getString(KEY_ATTENDANCE, null) ?: return emptyMap()
        // 날짜 하나가 깨져도 그날만 버린다. 예전엔 한 칸만 어긋나도 빈 맵을 돌려줬고, 다음 저장이
        // 그 빈 맵으로 원문을 덮어 출석 기록이 통째로 사라졌다.
        val obj = runCatching { JSONObject(raw) }.getOrElse {
            // 전체가 안 읽히면 원문을 따로 떠 둔다 — 다음 저장이 덮어도 복구할 거리가 남는다.
            if (prefs.getString(KEY_ATTENDANCE_CORRUPT, null) == null) prefs.putString(KEY_ATTENDANCE_CORRUPT, raw)
            return emptyMap()
        }
        return buildMap {
            obj.keys().forEach { day ->
                val arr = obj.optJSONArray(day) ?: return@forEach
                put(day, (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }.toSet())
            }
        }
    }

    fun saveAttendance(map: Map<String, Set<String>>) {
        // **어느 날짜를 고쳤는지** 적어 둔다(27.52.0) — 병합이 그 날짜만 이 기기 값으로 지키고 나머지는 원격을 받는다.
        val before = loadAttendance()
        val touched = (before.keys + map.keys).filter { before[it].orEmpty() != map[it].orEmpty() }
        writeAttendance(map)
        if (touched.isNotEmpty()) saveAttendanceDirtyDays(loadAttendanceDirtyDays() + touched)
        // 아직 클라우드에 못 올린 출석이라는 표시 — 다음 pull 이 이 값을 덮지 못하게 막는다.
        // (→ [importSnapshotJson] · [clearAttendanceDirty])
        prefs.putBoolean(KEY_ATTENDANCE_DIRTY, true)
        changed()
    }

    private fun writeAttendance(map: Map<String, Set<String>>) {
        val obj = JSONObject()
        map.forEach { (day, set) -> obj.put(day, JSONArray(set.toList())) }
        prefs.putString(KEY_ATTENDANCE, obj.toString())
    }

    /** 아직 못 올린 출석의 **날짜들**. 표시([KEY_ATTENDANCE_DIRTY])는 켜졌는데 비어 있으면 이 기능 이전에 찍힌 것이다. */
    private fun loadAttendanceDirtyDays(): Set<String> {
        val raw = prefs.getString(KEY_ATTENDANCE_DIRTY_DAYS, null) ?: return emptySet()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptySet()
        return (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }.toSet()
    }

    private fun saveAttendanceDirtyDays(days: Set<String>) {
        prefs.putString(KEY_ATTENDANCE_DIRTY_DAYS, JSONArray(days.toList()).toString())
    }

    /**
     * 받은 출석([incoming])에 **이 기기가 고치고 아직 못 올린 날짜만** 덮어 합친다.
     *
     * 예전엔 못 올린 출석이 하나라도 있으면 원격 출석을 날짜 구분 없이 전부 건너뛰고, 올릴 때도 이 기기 지도로
     * 원격을 통째로 덮었다. 며칠 만에 켠 기기가 오늘 출석 하나를 지키려고 다른 기기가 올려 둔 그 사이 날짜들을
     * 전부 지웠다(27.52.0). 날짜 단위로 합치면 오늘은 이 기기 값이, 나머지는 원격 값이 남는다.
     *
     * 해제(`toggleAttendance`)도 그 날짜가 적혀 있으므로 그대로 전파된다 — 합집합이 아니라 "고친 날짜는 이 기기".
     */
    private fun mergeAttendance(incoming: Map<String, Set<String>>): Map<String, Set<String>> {
        val local = loadAttendance()
        // 표시만 있고 날짜가 없으면(옛 버전이 찍은 것) 이 기기에 있는 날짜 전부를 고친 것으로 본다.
        val dirty = loadAttendanceDirtyDays().ifEmpty { local.keys }
        val merged = incoming.toMutableMap()
        dirty.forEach { day ->
            val mine = local[day].orEmpty()
            if (mine.isEmpty()) merged.remove(day) else merged[day] = mine
        }
        return merged
    }

    /**
     * 출석을 클라우드로 올렸다 — 이제 원격이 로컬과 같으므로 다음 스냅샷은 그대로 받아도 된다.
     *
     * 푸시에 성공한 쪽([com.gatcha.log.data.SpendingViewModel] 의 cloudPush)이 부른다.
     */
    fun clearAttendanceDirty() {
        prefs.putBoolean(KEY_ATTENDANCE_DIRTY, false)
        prefs.remove(KEY_ATTENDANCE_DIRTY_DAYS)
    }

    /** 지금 저장된 출석 원문 — 푸시 **직전**에 떠 두고 [clearAttendanceDirtyIfUnchanged] 에 넘긴다. */
    fun attendanceRaw(): String? = prefs.getString(KEY_ATTENDANCE, null)

    /**
     * 올린 스냅샷에 실린 출석이 **지금도 그대로일 때만** 표시를 푼다.
     *
     * 포그라운드 복귀 때 클라우드 동기화와 자동 출석이 동시에 돈다. 푸시가 스냅샷을 뜬 **뒤**
     * 자동 출석이 저장하면, 무조건 푸는 [clearAttendanceDirty] 는 올라가지도 않은 오늘 출석의
     * 보호를 풀어 버리고 다음 pull 이 그것을 지운다. 떠 둔 원문과 다르면 표시를 남겨 두고
     * 다음 푸시가 새 출석을 올린 뒤에 푼다.
     */
    fun clearAttendanceDirtyIfUnchanged(pushedRaw: String?) {
        if (attendanceRaw() == pushedRaw) clearAttendanceDirty()
    }


    // ---------------------------------------------------------------- 천장 카운터 (gameKey -> PityState)
    fun loadPity(): Map<String, PityState> {
        val raw = prefs.getString(KEY_PITY, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { g ->
                    val o = obj.getJSONObject(g)
                    put(g, PityState(o.optInt("count"), o.optBoolean("guaranteed")))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun savePity(map: Map<String, PityState>) {
        val obj = JSONObject()
        map.forEach { (g, s) -> obj.put(g, JSONObject().put("count", s.count).put("guaranteed", s.guaranteed)) }
        prefs.putString(KEY_PITY, obj.toString())
        stamp(KEY_PITY)
        changed()
    }

    // 이벤트 체크리스트는 27.43.5 에서 제거했다 — 양 플랫폼 어디에도 체크 UI 가 없어
    // 저장만 되고 읽히지 않는 상태였다. KEY_EVENT_CHECKS 는 **스냅샷 통과용으로만** 남긴다
    // (구버전 앱과 클라우드 공존 — KEY_HOME_CARDS 와 같은 처리).
    // saveEventChecks 는 스냅샷 왕복 테스트가 이 키를 실제로 채워 검증하는 데 쓴다.
    fun saveEventChecks(checks: Set<String>) {
        prefs.putString(KEY_EVENT_CHECKS, JSONArray(checks.toList()).toString())
        stamp(KEY_EVENT_CHECKS)
        changed()
    }

    // ---------------------------------------------------------------- 교환한 선물코드 (자동수집 목록에서 '받음' 표시)
    // 스냅샷 동기화 대상 — 재설치·기기변경·계정전환에도 '받음'이 유지되도록(미동기화 시 받은 코드가 다시 '받기 가능'으로 노출됨).
    fun loadRedeemedCodes(): Set<String> {
        val raw = prefs.getString(KEY_REDEEMED, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun saveRedeemedCodes(codes: Set<String>) {
        prefs.putString(KEY_REDEEMED, JSONArray(codes.toList()).toString())
        changed() // 스냅샷 포함 → 변경 시 클라우드 동기화 트리거
    }

    // ---------------------------------------------------------------- 교환 불가 선물코드 (목록에서 제거)
    // 서버가 '더는 못 받는다'고 답한 코드(만료·무효·수량 마감). 자동수집 목록은 이런 코드를 계속
    // 활성으로 실어 보내므로, 눌러봐야 실패만 하는 행을 남기지 않도록 걸러낸다.
    //
    // **클라우드 스냅샷에 넣지 않는다(로컬 전용).** '받음'과 달리 이건 계정 상태가 아니라 코드 자체의
    // 상태라 기기 간에 옮길 이유가 없고, 어차피 다시 눌러보면 같은 답이 온다. 스냅샷 병합은 과거
    // 지출 유실 사고가 났던 자리라 파생 가능한 데이터로 건드리지 않는다. (그래서 changed() 도 안 부른다)
    fun loadUnusableCodes(): Set<String> {
        val raw = prefs.getString(KEY_UNUSABLE, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun saveUnusableCodes(codes: Set<String>) {
        prefs.putString(KEY_UNUSABLE, JSONArray(codes.toList()).toString())
    }

    /**
     * 삭제된 지출 id(tombstone). 지출은 import 시 id 합집합으로 병합하므로(구/스테일 스냅샷이 최신 항목을
     * 지우지 못하게), 실제 삭제는 이 tombstone 으로만 전파한다. 단조 누적, 상한 2000(오래된 것부터 폐기).
     */
    fun loadDeletedSpendingIds(): Set<String> {
        val raw = prefs.getString(KEY_DELETED_SPENDINGS, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    /**
     * tombstone 합집합 추가(단조). changed() 는 호출부(saveSpendings)가 트리거하므로 여기선 생략.
     *
     * [at] 은 삭제 시각 — [KEY_DELETED_AT] 에 따로 적는다. 그보다 **나중에 수정된** 같은 id 는 살린다
     * (백업 복원). 시각 없는 옛 tombstone 은 예전처럼 무조건 지운다. 배열은 옛 버전 호환용으로 그대로 둔다.
     */
    fun addDeletedSpendingIds(ids: Set<String>, at: Long = currentTimeMillis()) {
        if (ids.isEmpty()) return
        // 새로 지운 id 를 **뒤로** 보낸다. 예전엔 이미 있던 id 가 제자리에 남고 상한 초과분을 앞에서 잘라,
        // 방금 지운 것이 오래된 것보다 먼저 버려질 수 있었다(버려지면 다른 기기에서 부활한다).
        val times = loadDeletedAt()
        ids.forEach { times[it] = maxOf(times[it] ?: 0L, at) }
        val merged = capTombstones((loadDeletedSpendingIds() - ids) + ids, times)
        prefs.putString(KEY_DELETED_SPENDINGS, JSONArray(merged).toString())
        val kept = merged.toSet()
        saveDeletedAt(times.filterKeys { it in kept })
    }

    /**
     * 삭제 기록을 상한까지 자른다 — **삭제 시각이 오래된 것부터** 버린다(시각 없는 옛 기록이 가장 오래된 것).
     *
     * 예전엔 병합에서 "이 기기에만 있는 것 + 들어온 것" 순서로 이어 붙여 앞에서 잘랐다. 원격이 상한(2,000)을
     * 채운 계정에서는 **방금 지운 것**이 맨 앞에 놓여 먼저 잘렸고, 지운 지출이 몇 초 뒤 되살아났다(27.52.0).
     */
    private fun capTombstones(ids: Set<String>, times: Map<String, Long>): List<String> {
        // **지운 지 [DELETED_SPENDINGS_MAX_AGE_MS] 가 넘은 기록은 버린다**(27.52.0) — 삭제는 이미 모든 기기에 퍼졌고,
        // 남겨 두면 문서 한도(1MiB)를 삭제 기록이 계속 차지한다. 시각이 없는 옛 기록과 복원 표식([RESTORED_AT])은 남긴다.
        // 그보다 오래 꺼 둔 기기가 돌아오면 그 지출이 되살아날 수 있다 — 한도로 잘리는 것과 같은 대가다.
        val oldest = currentTimeMillis() - DELETED_SPENDINGS_MAX_AGE_MS
        val live = ids.filter { id -> (times[id] ?: 0L).let { it <= RESTORED_AT || it >= oldest } }
        return if (live.size <= DELETED_SPENDINGS_MAX) live
        else live.sortedBy { times[it] ?: 0L }.takeLast(DELETED_SPENDINGS_MAX)
    }

    /**
     * 백업으로 되살리는 지출의 삭제 기록은 **지우지 않고 시각을 앞당긴다** — 없으면 아주 이른 시각을 적는다.
     *
     * 시각 없는 삭제 기록(9월 말 이전)은 수정 시각과 무관하게 지운다. 예전엔 복원 때 이 기기의 기록만 지웠는데,
     * 원격에 같은 기록이 남아 있어 직후 올리기에서 다시 합쳐지고 되살린 지출이 또 사라졌다(27.52.0).
     * 시각을 적어 두면 지금 수정한 것으로 찍힌 복원본이 이기고, 그 시각이 다른 기기로도 퍼진다.
     */
    private fun stampRestoredTombstones(ids: Set<String>, restoredAt: Long) {
        val tomb = loadDeletedSpendingIds()
        val hit = ids.filter { it in tomb }
        if (hit.isEmpty()) return
        val times = loadDeletedAt()
        hit.forEach { id ->
            val t = times[id] ?: 0L
            // 시각이 없으면 가장 이른 시각을, 있으면 복원 시각보다는 앞이 되게 — 같은 밀리초에 지우고 되살려도 복원이 이긴다.
            times[id] = if (t <= 0L) RESTORED_AT else minOf(t, restoredAt - 1)
        }
        saveDeletedAt(times)
    }

    /** 백업 복원처럼 **의도적으로 되살릴 때만** — 복원한 지출이 tombstone 에 걸려 걸러지지 않게. */
    fun removeDeletedSpendingIds(ids: Set<String>) {
        val cur = loadDeletedSpendingIds()
        if (ids.none { it in cur }) return
        prefs.putString(KEY_DELETED_SPENDINGS, JSONArray((cur - ids).toList()).toString())
        saveDeletedAt(loadDeletedAt() - ids)
    }

    /** id → 삭제 시각. 이 기능 이전(또는 옛 버전)에 지운 id 는 없다. */
    fun loadDeletedAt(): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_DELETED_AT, null) ?: return mutableMapOf()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return mutableMapOf()
        return buildMap { o.keys().forEach { k -> put(k, o.optLong(k, 0L)) } }.toMutableMap()
    }

    private fun saveDeletedAt(map: Map<String, Long>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        prefs.putString(KEY_DELETED_AT, o.toString())
    }

    /**
     * **아직 클라우드에 못 올린 변경이 있다**는 표시(27.52.0) — 올리기를 예약할 때 세우고, 올라가면 내린다.
     *
     * 예전엔 「진행 중인 올리기 작업이 있는가」로만 알았다. 재시도 세 번이 끝난 뒤에는 작업이 없으니, 그 상태로
     * 로그아웃하면 변경은 올라가지 않고 안내도 없었다. 값은 표시를 세운 시각이라, 올리는 사이에 또 바뀌었는지 가릴 수 있다.
     */
    fun markUnsynced() {
        prefs.putLong(KEY_UNSYNCED_AT, maxOf(currentTimeMillis(), prefs.getLong(KEY_UNSYNCED_AT, 0L) + 1))
    }
    fun unsyncedMark(): Long = prefs.getLong(KEY_UNSYNCED_AT, 0L)
    val hasUnsynced: Boolean get() = unsyncedMark() > 0L
    /** [mark] 를 읽은 뒤로 새 변경이 없었을 때만 표시를 내린다 — 올리는 사이에 바뀐 것은 다음 올리기 몫이다. */
    fun clearUnsyncedIf(mark: Long) {
        if (unsyncedMark() == mark) prefs.putLong(KEY_UNSYNCED_AT, 0L)
    }

    /** 가챠 기록 전체 삭제 시각 — 다른 기기의 옛 기록이 합집합 병합으로 되살아나지 않게. */
    fun markGachaCleared(at: Long) {
        prefs.putLong(KEY_GACHA_CLEARED_AT, maxOf(prefs.getLong(KEY_GACHA_CLEARED_AT, 0L), at))
    }

    /**
     * push 용 병합 — 이 기기 스냅샷([localJson])에 원격([remoteJson])을 합친 결과. **저장소를 건드리지 않는다.**
     *
     * 트랜잭션은 경합이 나면 이 계산을 몇 번이고 다시 돌리므로 부작용이 있으면 안 된다. 그래서 병합 규칙을
     * 새로 짜지 않고, 메모리 임시 저장소에 로컬을 넣은 뒤 원격을 [importSnapshotJson] 하는 방식으로
     * **pull 과 똑같은 규칙**을 재사용한다(두 경로의 규칙이 갈리면 기기마다 다른 결과가 나온다).
     */
    fun mergeForPush(localJson: String, remoteJson: String?): String {
        if (remoteJson.isNullOrBlank()) return localJson
        val scratch = GatchaRepository("merge", storeFactory = { InMemoryKvStore() }, secureFactory = { InMemorySecureStore() })
        // 이 기기의 스냅샷은 받은 값이 아니라 **내 값**이다 — 미래 시각 자르기를 걸지 않는다([importSnapshot] 의 trusted).
        scratch.importSnapshot(localJson, keepUnpushedAttendance = false, trusted = true)
        // 아직 못 올린 출석 날짜는 원격 값으로 덮지 않는다 — 실제 저장소의 표시와 날짜 목록을 그대로 옮긴다.
        if (prefs.getBoolean(KEY_ATTENDANCE_DIRTY, false)) {
            scratch.prefs.putBoolean(KEY_ATTENDANCE_DIRTY, true)
            prefs.getString(KEY_ATTENDANCE_DIRTY_DAYS, null)?.let { scratch.prefs.putString(KEY_ATTENDANCE_DIRTY_DAYS, it) }
        }
        scratch.importSnapshotJson(remoteJson)
        return scratch.exportSnapshotJson()
    }

    /**
     * 전체 삭제 시각. 이 시각까지 수정된(updatedAt ≤) 지출은 어느 기기 · 스냅샷에서 와도 버린다.
     *
     * 예전엔 전체 삭제도 id 마다 tombstone 을 남겼는데, 상한(2000)을 넘는 만큼은 잘려서 다른 기기에서
     * 되살아났다. 시각 하나면 건수와 무관하고 문서 크기도 늘지 않는다.
     */
    fun loadSpendingsClearedAt(): Long = prefs.getLong(KEY_SPENDINGS_CLEARED_AT, 0L)

    fun markSpendingsCleared(at: Long) {
        prefs.putLong(KEY_SPENDINGS_CLEARED_AT, maxOf(loadSpendingsClearedAt(), at))
    }

    /**
     * 백업 파일 복원 — 파일 속 지출을 **지금 수정한 것**으로 되살린다.
     *
     * 그냥 스냅샷처럼 병합하면 실수로 지운 뒤 복원할 때 tombstone · 전체 삭제 시각에 모두 걸려
     * "복원했어요" 만 뜨고 0건이었다. 사용자가 고른 파일이 정본이므로 삭제 기록보다 앞선다.
     */
    fun importBackupJson(json: String): Boolean {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return false
        // 백업 파일이 아니면 받지 않는다(27.52.0) — 가챠 기록 파일을 골라도 아무것도 안 바뀐 채 「백업을 복원했어요」가 떴다.
        if (BACKUP_MARKER_KEYS.none { o.has(it) }) return false
        o.optJSONArray(KEY_SPENDINGS)?.let { arr ->
            val now = currentTimeMillis()
            val ids = mutableSetOf<String>()
            val restamped = JSONArray()
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                s.optString("id").ifBlank { null }?.let { ids += it }
                restamped.put(s.put("updatedAt", now))
            }
            stampRestoredTombstones(ids, now)
            o.put(KEY_SPENDINGS, restamped)
        }
        // **파일의 삭제 기록은 받지 않는다**(27.52.0). 다른 계정 · 게스트에서 만든 파일의 전체 삭제 시각이나 삭제 목록이
        // 합쳐지면 복원받는 쪽의 멀쩡한 지출이 지워진다. 복원은 되살리는 일이지 지우는 일이 아니다.
        o.remove(KEY_DELETED_SPENDINGS); o.remove(KEY_DELETED_AT); o.remove(KEY_SPENDINGS_CLEARED_AT)
        // **가챠 기록은 합친다**(27.52.0). 예전엔 파일 목록을 정본으로 삼아 통째로 바꿨다 — 백업한 뒤에 가져온 기록이
        // 이 기기에서, 그리고 올리기를 거쳐 모든 기기에서 사라졌다. 여기서 바로 합치고 스냅샷 경로에는 넘기지 않는다
        // (그 경로는 「비운 시각」을 비교해, 이 기기가 한 번이라도 비운 적이 있으면 파일의 기록을 받지 않는다).
        o.optJSONArray(KEY_GACHA)?.let { fromFile ->
            val local = prefs.getString(KEY_GACHA, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
            prefs.putString(KEY_GACHA, unionGacha(local, fromFile).toString())
        }
        o.remove(KEY_GACHA); o.remove(KEY_GACHA_CLEARED_AT)
        // 나머지 키도 파일이 이기게 한다 — 수정 시각을 지금으로 찍지 않으면 이 기기에서 더 최근에 고친
        // 예산 · 천장이 복원을 막고, 다른 기기로도 복원 값이 퍼지지 않는다.
        val now = currentTimeMillis()
        o.put(KEY_META, JSONObject().apply { SYNC_META_KEYS.forEach { put(it, now) } })
        val attendanceBefore = if (o.has(KEY_ATTENDANCE)) loadAttendance().keys else emptySet()
        importSnapshotJson(o.toString(), keepUnpushedAttendance = false)
        // 복원한 출석은 **아직 못 올린 것**이다. 표시를 안 세우면 직후 올리기의 병합이 원격 출석으로 되돌려
        // 「백업을 복원했어요」 가 뜨고도 출석 이력은 그대로였다(27.52.0). 파일에 없어 빠진 날짜도 함께 적는다.
        if (o.has(KEY_ATTENDANCE)) {
            saveAttendanceDirtyDays(loadAttendanceDirtyDays() + attendanceBefore + loadAttendance().keys)
            prefs.putBoolean(KEY_ATTENDANCE_DIRTY, true)
        }
        return true
    }

    /** 가챠 기록 두 목록의 합집합 — 같은 id 는 앞 목록 것을 남긴다. id 없는 옛 기록은 그대로 둔다. */
    private fun unionGacha(first: JSONArray, second: JSONArray): JSONArray {
        val seen = HashSet<String>()
        val result = JSONArray()
        for (arr in listOf(first, second)) for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val id = r.optString("id")
            if (id.isBlank() || seen.add(id)) result.put(r)
        }
        return result
    }

    // ---------------------------------------------------------------- 읽은 홈 알림 넛징 키 — 로컬 전용(기기별 UI 상태)
    fun loadReadAlerts(): Set<String> {
        val raw = prefs.getString(KEY_READ_ALERTS, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun saveReadAlerts(keys: Set<String>) {
        // 스냅샷 미포함(로컬 전용) → changed() 미호출
        prefs.putString(KEY_READ_ALERTS, JSONArray(keys.toList()).toString())
    }

    // ---------------------------------------------------------------- 삭제(dismiss)한 홈 알림 키 — 로컬 전용(기기별 UI 상태)
    // 계산형 알림이라 조건이 유지되면 다시 뜨므로, 사용자가 지운 알림은 키로 영구 보관해 재노출을 막는다.
    // 키에 기간(월·날짜·배너명)이 들어 있어 다음 기간엔 자연 만료된다(readAlerts 와 동일 규칙).
    fun loadDismissedAlerts(): Set<String> {
        val raw = prefs.getString(KEY_DISMISSED_ALERTS, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun saveDismissedAlerts(keys: Set<String>) {
        // 스냅샷 미포함(로컬 전용) → changed() 미호출
        prefs.putString(KEY_DISMISSED_ALERTS, JSONArray(keys.toList()).toString())
    }

    // 구독(정기결제) 저장/복원은 여기 있었다 — 기능째 걷어냈다(2026-09-09).





    /** 최고 무지출 스트릭(일) — 단조 증가 기록. */
    fun loadBestNoSpend(): Int = prefs.getInt(KEY_BEST_NOSPEND, 0)
    fun saveBestNoSpend(days: Int) { prefs.putInt(KEY_BEST_NOSPEND, days); changed() }

    /** 획득한 절약 배지 id 집합 — 단조 증가. */
    fun loadEarnedBadges(): Set<String> {
        val raw = prefs.getString(KEY_BADGES, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun saveEarnedBadges(ids: Set<String>) {
        prefs.putString(KEY_BADGES, JSONArray(ids.toList()).toString())
        changed()
    }

    // ---------------------------------------------------------------- 가챠 기록 (UIGF/SRGF)
    fun loadGachaRecords(): List<GachaRecord> = GachaReport.fromJsonArray(prefs.getString(KEY_GACHA, null))
    fun saveGachaRecords(records: List<GachaRecord>) {
        prefs.putString(KEY_GACHA, GachaReport.toJsonArray(records))
        changed() // 스냅샷(클라우드/파일 백업)에 포함되므로 변경 시 동기화 트리거
    }

    // ---------------------------------------------------------------- 픽업 배너 캐시 (로컬 전용 — 백그라운드 마감 알림 점검용)
    /** 최근 로드한 활성 픽업 배너. 백그라운드(NotificationChecker)가 네트워크 없이 마감 임박을 판정하도록 캐시. */
    fun loadActiveBanners(): List<GachaBanner> {
        val raw = prefs.getString(KEY_BANNERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                GachaBanner(
                    game = o.optString("game", ""),
                    name = o.optString("name", ""),
                    type = o.optString("type", "character"),
                    endMillis = o.optLong("endMillis", 0L),
                    startMillis = o.optLong("startMillis", 0L),
                    version = o.optString("version", ""),
                    // 옛 캐시엔 없다 → 빈 문자열(아이콘 없이 이름만 그린다).
                    iconUrl = o.optString("iconUrl", ""),
                    bannerName = o.optString("bannerName", ""),
                    lineup = o.optJSONArray("lineup")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                    lineupIcons = o.optJSONArray("lineupIcons")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                )
            }
        }.getOrDefault(emptyList())
    }

    /** 배너 캐시 저장. 로컬 전용이라 클라우드 동기화([changed])를 트리거하지 않는다. */
    fun saveActiveBanners(list: List<GachaBanner>) {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(JSONObject().apply {
                put("game", b.game); put("name", b.name); put("type", b.type)
                put("endMillis", b.endMillis); put("startMillis", b.startMillis); put("version", b.version)
                put("iconUrl", b.iconUrl)
                put("bannerName", b.bannerName); put("lineup", JSONArray(b.lineup)); put("lineupIcons", JSONArray(b.lineupIcons))
            })
        }
        prefs.putString(KEY_BANNERS, arr.toString())
    }

    // ---------------------------------------------------------------- 전투 진행도 캐시 (로컬 전용 — 시즌 마감 알림 점검용)
    /** 최근 로드한 전투 콘텐츠 진행도. 백그라운드가 네트워크 없이 시즌 마감 임박을 판정하도록 캐시. */
    fun loadCombatModes(): List<CombatMode> {
        val raw = prefs.getString(KEY_COMBAT, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CombatMode(
                    game = o.optString("game", ""),
                    name = o.optString("name", ""),
                    stars = o.optInt("stars", 0),
                    maxStars = o.optInt("maxStars", 0),
                    detail = o.optString("detail", ""),
                    endMillis = o.optLong("endMillis", 0L),
                    hasData = o.optBoolean("hasData", true),
                    badge = o.optString("badge", ""),
                )
            }
        }.getOrDefault(emptyList())
    }

    /** 전투 진행도 캐시 저장. 배너 캐시와 동일하게 로컬 전용(클라우드 동기화 미트리거). */
    fun saveCombatModes(list: List<CombatMode>) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(JSONObject().apply {
                put("game", c.game); put("name", c.name)
                put("stars", c.stars); put("maxStars", c.maxStars)
                put("detail", c.detail); put("endMillis", c.endMillis); put("hasData", c.hasData); put("badge", c.badge)
            })
        }
        prefs.putString(KEY_COMBAT, arr.toString())
    }

    // ------------------------------------------------- 엔드 콘텐츠 클리어 편성 캐시 (로컬 전용)
    /**
     * 층·간별로 어떤 캐릭터를 썼는지. **시즌 2개치를 3게임 × 3모드까지 받는 무거운 호출**이라
     * 화면에 들어갈 때마다 부를 수 없다 — 받은 걸 캐시에 두고 화면은 캐시부터 그린다.
     */
    fun loadCombatClears(): List<CombatClear> {
        val raw = prefs.getString(KEY_COMBAT_CLEAR, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CombatClear(
                    game = o.optString("game", ""),
                    mode = o.optString("mode", ""),
                    season = o.optString("season", ""),
                    current = o.optBoolean("current", true),
                    maxTotal = o.optInt("maxTotal", 0),
                    scoreLabel = o.optString("scoreLabel", ""),
                    note = o.optString("note", ""),
                    // 27.60.0 이전 캐시엔 없다 — 0(모름)이면 「마지막 기록」을 안 그리고, 다음 새로고침에 채워진다.
                    lastMillis = o.optLong("lastMillis", 0L),
                    rooms = o.optJSONArray("rooms").let { rs ->
                        (0 until (rs?.length() ?: 0)).mapNotNull { ri ->
                            val r = rs?.optJSONObject(ri) ?: return@mapNotNull null
                            CombatRoom(
                                name = r.optString("name", ""),
                                stars = r.optInt("stars", 0),
                                maxStars = r.optInt("maxStars", 0),
                                detail = r.optString("detail", ""),
                                rating = r.optString("rating", ""),
                                firstHalf = avatarsFrom(r.optJSONArray("first")),
                                secondHalf = avatarsFrom(r.optJSONArray("second")),
                                firstLabel = r.optString("firstLabel", "전반"),
                                secondLabel = r.optString("secondLabel", "후반"),
                            )
                        }
                    },
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun avatarsFrom(arr: JSONArray?): List<CombatAvatar> =
        (0 until (arr?.length() ?: 0)).mapNotNull { i ->
            val a = arr?.optJSONObject(i) ?: return@mapNotNull null
            CombatAvatar(
                id = a.optInt("id", 0),
                name = a.optString("name", ""),
                iconUrl = a.optString("icon", ""),
                level = a.optInt("level", 0),
                rarity = a.optInt("rarity", 0),
                isBuddy = a.optBoolean("buddy", false),
            )
        }

    private fun avatarsTo(list: List<CombatAvatar>): JSONArray {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().apply {
                put("id", a.id); put("name", a.name); put("icon", a.iconUrl)
                put("level", a.level); put("rarity", a.rarity); if (a.isBuddy) put("buddy", true)
            })
        }
        return arr
    }

    /** 클리어 편성 캐시 저장. 전투 진행도 캐시와 동일하게 로컬 전용(클라우드 동기화 미트리거). */
    fun saveCombatClears(list: List<CombatClear>) {
        val arr = JSONArray()
        list.forEach { c ->
            val rooms = JSONArray()
            c.rooms.forEach { r ->
                rooms.put(JSONObject().apply {
                    put("name", r.name); put("stars", r.stars); put("maxStars", r.maxStars)
                    put("detail", r.detail); put("rating", r.rating)
                    put("first", avatarsTo(r.firstHalf)); put("second", avatarsTo(r.secondHalf))
                    put("firstLabel", r.firstLabel); put("secondLabel", r.secondLabel)
                })
            }
            arr.put(JSONObject().apply {
                put("game", c.game); put("mode", c.mode); put("season", c.season)
                put("current", c.current); put("rooms", rooms); put("maxTotal", c.maxTotal); put("scoreLabel", c.scoreLabel); put("note", c.note); put("lastMillis", c.lastMillis)
            })
        }
        prefs.putString(KEY_COMBAT_CLEAR, arr.toString())
    }

    // ------------------------------------------------- HoYoLAB 뽑기 기록 캐시 (로컬 전용)
    /**
     * 게임마다 키 하나(`hoyo_gacha_records_hsr` · `_zzz`) → `{v, uid, fetchedAt, raw}`([HoyoGachaLogic.cacheEntry]).
     * 응답 본문만 담고 토큰 · 쿠키는 없다. 백업 · 클라우드 동기화에 싣지 않는다([SNAPSHOT_KEYS] 밖). 깨졌으면 없는 것으로 본다.
     * 옛 한 덩어리 키([KEY_HOYO_GACHA])는 읽지 않는다 — 첫 저장 · 비우기 때 지우고, 다음 조회에서 다시 받는다.
     */
    fun loadHoyoGacha(game: String): JSONObject? =
        runCatching { prefs.getString(hoyoGachaKey(game), null)?.let { JSONObject(it) } }.getOrNull()

    /** 한 게임치를 통째로 갈아끼운다. [entry] 가 null 이면 그 게임만 지운다. */
    fun saveHoyoGacha(game: String, entry: JSONObject?) {
        prefs.remove(KEY_HOYO_GACHA)
        if (entry == null) prefs.remove(hoyoGachaKey(game)) else prefs.putString(hoyoGachaKey(game), entry.toString())
    }

    /** 연동 해제 · 계정 전환 — 다른 사람 기록이 되므로 통째로 지운다(옛 한 덩어리 키 포함). */
    fun clearHoyoGacha() {
        prefs.remove(KEY_HOYO_GACHA)
        listOf("hsr", "zzz").forEach { prefs.remove(hoyoGachaKey(it)) }
    }

    private fun hoyoGachaKey(game: String) = "${KEY_HOYO_GACHA}_$game"

    // ---------------------------------------------------------------- 캐릭터 소속 캐시 (로컬 전용)
    /**
     * 캐릭터 소속(원신 국가·스타레일 진영) — 키는 "게임키:캐릭터id".
     *
     * 도감에서 받아 오는 값이라 상세에 들어선 뒤에야 도착한다. 그러면 배지가 **뒤늦게 튀어나온다.**
     * 한 번 받은 값은 바뀌지 않으므로 남겨 두고, 다음부터는 화면이 뜨는 순간 함께 그린다.
     */
    fun loadCharCamps(): Map<String, String> {
        val raw = prefs.getString(KEY_CHAR_CAMPS, null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            // 빈 값도 그대로 싣는다 — "물어봤는데 없더라"는 기록이라 지우면 매번 다시 묻는다.
            buildMap { o.keys().forEach { k -> put(k, o.optString(k)) } }
        }.getOrDefault(emptyMap())
    }

    fun saveCharCamps(map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        prefs.putString(KEY_CHAR_CAMPS, o.toString())
    }

    // ---------------------------------------------------------------- 실시간 노트 캐시 (로컬 전용 — 예약 알림 계산용)
    /** 최근 받아온 실시간 노트. '재화가 가득 차는 시각'을 앱 실행 없이 예약하는 데 쓴다. */
    fun loadLiveNotes(): List<LiveNote> {
        val raw = prefs.getString(KEY_NOTES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LiveNote(
                    game = o.optString("game", ""),
                    currentResin = o.optInt("cur", 0),
                    maxResin = o.optInt("max", 0),
                    resinFullAtMillis = o.optLong("fullAt", 0L),
                    dailyTaskCount = o.optInt("daily", 0),
                    maxDailyTaskCount = o.optInt("dailyMax", 0),
                    weeklyDone = o.optInt("weekly", 0),
                    weeklyTotal = o.optInt("weeklyMax", 0),
                    // ⚠️ 부가 통계도 **반드시 함께 복원한다.** 예전엔 저장도 복원도 안 해서,
                    // 캐시로 그린 첫 화면에는 예비 개척력·파견 같은 칸이 통째로 없다가 응답이
                    // 오면 나타났다 — 새로고침마다 값이 나타났다 사라졌다 했다(2026-09-08 제보).
                    extras = o.optJSONArray("extras")?.let { arr2 ->
                        (0 until arr2.length()).mapNotNull { j ->
                            val e = arr2.optJSONObject(j) ?: return@mapNotNull null
                            val label = e.optString("l")
                            if (label.isBlank()) null
                            else NoteStat(label, e.optString("v"), e.optBoolean("h"))
                        }
                    }.orEmpty(),
                )
            }
        }.getOrDefault(emptyList())
    }

    /** 실시간 노트 캐시 저장. 배너·전투 캐시와 동일하게 로컬 전용(클라우드 동기화 미트리거). */
    fun saveLiveNotes(list: List<LiveNote>) {
        val arr = JSONArray()
        list.forEach { n ->
            arr.put(JSONObject().apply {
                put("game", n.game)
                put("cur", n.currentResin); put("max", n.maxResin)
                put("fullAt", n.resinFullAtMillis)
                put("daily", n.dailyTaskCount); put("dailyMax", n.maxDailyTaskCount)
                put("weekly", n.weeklyDone); put("weeklyMax", n.weeklyTotal)
                if (n.extras.isNotEmpty()) {
                    put(
                        "extras",
                        JSONArray().apply {
                            n.extras.forEach { e ->
                                put(
                                    JSONObject().apply {
                                        put("l", e.label); put("v", e.value)
                                        if (e.highlight) put("h", true)
                                    },
                                )
                            }
                        },
                    )
                }
            })
        }
        prefs.putString(KEY_NOTES, arr.toString())
    }

    // ---------------------------------------------------------------- 일정·공지 캐시 (로컬 전용 — 홈 즉시 표출용)
    /**
     * 홈의 '이번주 일정'·'게임 소식' 카드는 배너·노트와 달리 **디스크 캐시가 없어서**, 앱을 켤 때마다
     * ennead 응답이 올 때까지 빈 채로 있었다(배너·오늘 할 일은 캐시로 즉시 차는데 그 둘만 늦게 나타남).
     * 배너 캐시와 같은 stale-while-revalidate 로 맞춘다 — 지난 값을 먼저 그리고 응답이 오면 교체.
     */
    fun loadGameEvents(): List<GameEvent> = readList(KEY_EVENTS) { o ->
        GameEvent(
            game = o.optString("game", ""),
            name = o.optString("name", ""),
            endMillis = o.optLong("endMillis", 0L),
            reward = o.optString("reward", ""),
            // 옛 캐시엔 이 키가 없다 → 0(모름). 타임라인이 0 을 '시작 미상'으로 따로 그린다.
            startMillis = o.optLong("startMillis", 0L),
            // 옛 캐시엔 없다 → 빈 목록, 일정 줄이 글자 부제로 폴백한다.
            rewardItems = readRewardItems(o),
            // 옛 캐시엔 없다 → 빈 값(시트가 「상세 설명이 없어요」 · 이미지 없음으로 그린다).
            description = o.optString("description", ""),
            imageUrl = o.optString("imageUrl", ""),
            typeName = o.optString("typeName", ""),
        )
    }

    fun saveGameEvents(list: List<GameEvent>) = writeList(KEY_EVENTS, list) { e ->
        JSONObject().apply {
            put("game", e.game); put("name", e.name)
            put("endMillis", e.endMillis); put("reward", e.reward)
            put("startMillis", e.startMillis)
            put("description", e.description); put("imageUrl", e.imageUrl); put("typeName", e.typeName)
            putRewardItems(e.rewardItems)
        }
    }

    fun loadChallenges(): List<GameChallenge> = readList(KEY_CHALLENGES) { o ->
        GameChallenge(
            game = o.optString("game", ""),
            name = o.optString("name", ""),
            typeName = o.optString("typeName", ""),
            endMillis = o.optLong("endMillis", 0L),
            reward = o.optString("reward", ""),
            startMillis = o.optLong("startMillis", 0L),
            rewardItems = readRewardItems(o),
        )
    }

    fun saveChallenges(list: List<GameChallenge>) = writeList(KEY_CHALLENGES, list) { c ->
        JSONObject().apply {
            put("game", c.game); put("name", c.name); put("typeName", c.typeName)
            put("endMillis", c.endMillis); put("reward", c.reward)
            put("startMillis", c.startMillis)
            putRewardItems(c.rewardItems)
        }
    }

    private fun readRewardItems(o: JSONObject): List<RewardItem> = o.optJSONArray("rewardItems")?.let { arr ->
        (0 until arr.length()).mapNotNull { i ->
            val r = arr.optJSONObject(i) ?: return@mapNotNull null
            RewardItem(r.optString("n"), r.optString("i"), r.optInt("a", 0)).takeIf { it.name.isNotBlank() }
        }
    }.orEmpty()

    private fun JSONObject.putRewardItems(items: List<RewardItem>) {
        if (items.isEmpty()) return
        put("rewardItems", JSONArray().apply {
            items.forEach { put(JSONObject().apply { put("n", it.name); put("i", it.iconUrl); put("a", it.amount) }) }
        })
    }

    fun loadGameNews(): List<NewsItem> = readList(KEY_NEWS) { o ->
        NewsItem(
            game = o.optString("game", ""),
            id = o.optString("id", ""),
            title = o.optString("title", ""),
            createdAtMillis = o.optLong("createdAt", 0L),
            bannerUrl = o.optString("banner", ""),
            url = o.optString("url", ""),
            summary = o.optString("summary", ""),
            // 출처를 잃으면 캐시에서 연 공지가 본문을 못 찾는다(호요 경로로 잘못 간다).
            // 구버전 캐시엔 이 키가 없으므로 ENNEAD 로 떨어뜨린다 — 그때는 호요 3게임뿐이었다.
            source = runCatching { NewsSource.valueOf(o.optString("source", "")) }.getOrDefault(NewsSource.ENNEAD),
            bodyRef = o.optString("bodyRef", ""),
        )
    }

    /**
     * 공지 캐시 저장 — **최신 [NEWS_CACHE_MAX] 건만, [summary] 는 [NEWS_SUMMARY_MAX] 자로 잘라서.**
     * 목록 API 가 주는 `description` 은 본문 전문(공지 하나가 수만 자)이라 그대로 담으면 prefs 에
     * 메가바이트가 들어간다. 캐시의 목적은 홈 카드·목록을 먼저 그리는 것뿐이고, 상세 본문은
     * 어차피 [com.gatcha.log.data.api.NewsApi.article] 로 따로 받는다.
     */
    fun saveGameNews(list: List<NewsItem>) =
        writeList(KEY_NEWS, list.sortedByDescending { it.createdAtMillis }.take(NEWS_CACHE_MAX)) { n ->
            JSONObject().apply {
                put("game", n.game); put("id", n.id); put("title", n.title)
                put("createdAt", n.createdAtMillis); put("banner", n.bannerUrl); put("url", n.url)
                put("summary", n.summary.take(NEWS_SUMMARY_MAX))
                put("source", n.source.name); put("bodyRef", n.bodyRef)
            }
        }

    /** 로컬 전용 리스트 캐시 읽기 — 형식이 깨졌으면 조용히 빈 목록(캐시는 없어도 그만이다). */
    private fun <T> readList(key: String, item: (JSONObject) -> T): List<T> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i -> item(arr.getJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    /** 로컬 전용 리스트 캐시 쓰기 — 클라우드 동기화([changed])는 트리거하지 않는다. */
    private fun <T> writeList(key: String, list: List<T>, item: (T) -> JSONObject) {
        val arr = JSONArray()
        list.forEach { arr.put(item(it)) }
        prefs.putString(key, arr.toString())
    }

    // ---------------------------------------------------------------- 유효옵션 사용자 설정
    /**
     * 캐릭터별 유효옵션 직접 설정. 키=[keyStatOverrideKey]("genshin:10000030"), 값=StatTok 이름 집합.
     * 앱 룰은 추정일 뿐이라(특히 원신 기본값·미매핑 캐릭) 사용자가 덮어쓸 수 있어야 한다.
     */
    fun loadKeyStatOverrides(): Map<String, Set<String>> {
        val raw = prefs.getString(KEY_KEYSTAT_OVERRIDE, null) ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            buildMap {
                root.keys().forEach { k ->
                    val arr = root.optJSONArray(k) ?: return@forEach
                    put(k, (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet())
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveKeyStatOverrides(map: Map<String, Set<String>>) {
        val root = JSONObject()
        map.forEach { (k, v) ->
            if (v.isEmpty()) return@forEach   // 빈 집합 = 설정 해제 → 저장하지 않는다(룰로 되돌아감)
            root.put(k, JSONArray().apply { v.forEach { put(it) } })
        }
        prefs.putString(KEY_KEYSTAT_OVERRIDE, root.toString())
    }

    // ---------------------------------------------------------------- 숙제 관측 기록 (로컬 전용 — 완주율 계산)
    /**
     * 게임별 일일·주간 숙제 완료 기록. HoYoLAB 은 '지금 상태'만 주므로 완주율을 내려면
     * 앱이 노트를 받을 때마다 그날 결과를 여기 적어야 한다.
     * **기기에서 관측한 기록**이라 클라우드 스냅샷에는 넣지 않는다(기기마다 켠 시점이 달라 병합이 무의미).
     */
    fun loadTaskLogs(): Map<String, GameTaskLog> {
        val raw = prefs.getString(KEY_TASK_LOG, null) ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            buildMap {
                root.keys().forEach { gameKey ->
                    val o = root.optJSONObject(gameKey) ?: return@forEach
                    put(gameKey, GameTaskLog(daily = boolMap(o.optJSONObject("d")), weekly = boolMap(o.optJSONObject("w"))))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveTaskLogs(logs: Map<String, GameTaskLog>) {
        val root = JSONObject()
        logs.forEach { (gameKey, log) ->
            root.put(gameKey, JSONObject().apply {
                put("d", JSONObject().apply { log.daily.forEach { (k, v) -> put(k, v) } })
                put("w", JSONObject().apply { log.weekly.forEach { (k, v) -> put(k, v) } })
            })
        }
        prefs.putString(KEY_TASK_LOG, root.toString())
    }

    private fun boolMap(o: JSONObject?): Map<String, Boolean> {
        o ?: return emptyMap()
        return buildMap { o.keys().forEach { k -> put(k, o.optBoolean(k, false)) } }
    }

    // ---------------------------------------------------------------- 스냅샷 (전체 데이터 직렬화 — 클라우드/파일 백업 공용)
    /**
     * 계정의 모든 데이터를 단일 JSON 객체로 모은다(클라우드 push·파일 백업 공용).
     *
     * ## 마이그레이션이 붙은 키를 다룰 때
     *
     * **값만 싣지 말고 그 값을 해석하는 기준(버전)도 함께 싣는다.** 스냅샷은 저장소 마이그레이션과
     * 별개 경로라, 변환 코드만 고치면 이쪽을 놓치기 쉽다 — 실제로 강조색에서 한 번 났다.
     *
     * export 가 내보내는 값은 대개 **이미 변환된 값**이다(`loadAccentIndex` 처럼 읽기 함수가
     * 변환까지 한다). 그런데 import 가 버전 플래그를 함께 복원하지 않으면 받는 쪽 버전이 0 으로
     * 남아 **이미 변환된 값에 변환이 또 걸린다.** 증상은 두 가지로 나온다.
     *
     *  1. 클라우드에서 복원할 때마다 값이 한 칸씩 밀린다(강조색: 틸 → 머스터드).
     *  2. 두 기기가 서로의 스냅샷을 계속 '변경'으로 인식해 **끝없이 밀어 올린다**
     *     ([GatchaRepositorySnapshotTest] 의 왕복 멱등성이 이걸 잡는다).
     *
     * 반대로 import 에서 버전을 무조건 현재값으로 박아도 안 된다 — 옛 스냅샷의 **필요한** 변환까지
     * 건너뛰어 값이 틀어진다. 기준을 실제로 실어 나르고, 키가 없으면(옛 스냅샷) 0 으로 읽는다.
     *
     * 즉 새 마이그레이션을 붙일 때 손댈 곳은 세 군데다: 읽기 함수 · [exportSnapshot] · [importSnapshotJson].
     */
    fun exportSnapshot(): JSONObject {
        // 싣는 키와 순서는 [SNAPSHOT_KEYS] 한 곳에 있다(27.52.0) — 예전엔 여기 · 가져오기 · 수정 시각 목록 · 백업 판별이
        // 저마다 키를 적어 두어, 서로 맞는지 볼 방법이 눈대조뿐이었다.
        val o = JSONObject()
        SNAPSHOT_KEYS.forEach { it.write(this, o) }
        return o
    }

    /**
     * 저장된 원문을 JSON 으로 읽어 싣는다. **값 하나가 깨져 있어도 내보내기는 끝낸다**(27.52.0) — 예전엔 예외가 그대로
     * 올라가 올리기 · 「백업 내보내기」에서 앱이 죽을 수 있었다(읽는 쪽은 이미 키마다 견디게 돼 있다). 깨진 키는 싣지
     * 않는다 — 받는 쪽은 없는 키를 건드리지 않으므로 원격 · 다른 기기의 값이 그대로 남는다.
     */
    private fun putStoredArray(o: JSONObject, key: String) {
        val raw = prefs.getString(key, null) ?: return
        runCatching { JSONArray(raw) }.onSuccess { o.put(key, it) }
            .onFailure { println("GatchaRepository: 깨진 저장 값은 내보내지 않음 — $key") }
    }
    private fun putStoredObject(o: JSONObject, key: String) {
        val raw = prefs.getString(key, null) ?: return
        runCatching { JSONObject(raw) }.onSuccess { o.put(key, it) }
            .onFailure { println("GatchaRepository: 깨진 저장 값은 내보내지 않음 — $key") }
    }
    private fun putStoredString(o: JSONObject, key: String) {
        prefs.getString(key, null)?.let { o.put(key, it) }
    }

    /** 스냅샷에 실리는 키 전부 — 테스트가 내보내기와 가져오기가 어긋나지 않았는지 보는 데 쓴다([SNAPSHOT_KEYS]). */
    internal fun snapshotKeyNames(): List<String> = SNAPSHOT_KEY_NAMES

    /** 계정의 모든 데이터를 단일 JSON 문자열로 직렬화(Firestore 저장·파일 백업용). */
    fun exportSnapshotJson(): String = exportSnapshot().toString()

    /**
     * Firestore/백업 파일에서 받은 스냅샷 JSON 을 로컬에 반영. (onChange 미발생 → 푸시 루프 방지)
     *
     * @param keepUnpushedAttendance 아직 못 올린 로컬 출석이 있으면 스냅샷의 출석을 받지 않는다.
     *   클라우드 pull 용이다. **백업 파일 복원은 false** — 사용자가 고른 파일이 정본이고, 게스트는 푸시가
     *   돌지 않아 이 표시가 늘 켜져 있으므로 막으면 백업의 출석 이력이 통째로 빠진다.
     */
    fun importSnapshotJson(json: String, keepUnpushedAttendance: Boolean = true) =
        importSnapshot(json, keepUnpushedAttendance, trusted = false)

    /**
     * @param trusted 이 기기 자신의 스냅샷이다([mergeForPush] 의 밑바탕) — 「받은 시각은 지금을 넘지 못한다」를 걸지 않는다.
     *   걸면 시계가 빠른 기기가 찍은 지출을 지운 기록(그 지출의 수정 시각 바로 뒤로 찍힌다)이 지금으로 잘려,
     *   곧이어 합치는 원격의 그 지출을 이기지 못하고 되살아난다.
     */
    private fun importSnapshot(json: String, keepUnpushedAttendance: Boolean, trusted: Boolean) {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return
        // 지출: id 기준 합집합 병합 + 삭제 tombstone 적용 — 구/스테일 스냅샷이 최신 로컬 지출을 덮어 삭제하지
        // 못하게 한다. 실제 삭제는 tombstone(deleted_spendings)으로만 전파. (이번 유실 사고 재발 방지)
        // 키마다 따로 감싼다 — 스냅샷 한 칸의 타입이 어긋나면(`getLong` 에 실수 등) 예외가 호출부까지 올라가
        // 켤 때마다 동기화에서 죽었다. 깨진 키만 건너뛰고 나머지는 받는다.
        fun step(block: () -> Unit) { runCatching(block).onFailure { println("GatchaRepository: 스냅샷 키 건너뜀 — ${it.message}") } }
        val now = currentTimeMillis()
        step {
            val incomingTomb: Set<String> = o.optJSONArray(KEY_DELETED_SPENDINGS)?.let { t ->
                (0 until t.length()).mapNotNull { t.optString(it).ifBlank { null } }.toSet()
            }.orEmpty()
            if (incomingTomb.isNotEmpty()) {
                // tombstone 합집합 영속(삭제 전파). 삭제 시각은 id 마다 늦은 쪽.
                val inTimes = o.optJSONObject(KEY_DELETED_AT)
                val times = loadDeletedAt()
                // 받은 시각은 지금을 넘지 못한다 — 미래 값이 들어오면 그 지출은 다시 만들어도 계속 지워진다.
                // **단, 그 지출의 수정 시각 바로 뒤까지는 받는다**(27.52.0). 삭제 시각은 지운 지출의 수정 시각보다 뒤로 찍히므로
                // ([SpendingViewModel.deleteSpendings]), 시계가 빠른 기기가 만든 지출을 지운 기록은 정당하게 미래일 수 있다.
                val stampOf: Map<String, Long> =
                    if (trusted || incomingTomb.none { (inTimes?.optLong(it, 0L) ?: 0L) > now }) emptyMap()
                    else buildMap {
                        val local = prefs.getString(KEY_SPENDINGS, null)?.let { runCatching { JSONArray(it) }.getOrNull() }
                        for (list in listOfNotNull(local, o.optJSONArray(KEY_SPENDINGS))) for (i in 0 until list.length()) {
                            val sp = list.optJSONObject(i) ?: continue
                            val id = sp.optString("id")
                            if (id in incomingTomb) put(id, maxOf(get(id) ?: 0L, sp.optLong("updatedAt", 0L)))
                        }
                    }
                incomingTomb.forEach { id ->
                    val t = inTimes?.optLong(id, 0L)?.takeIf { it > 0 } ?: return@forEach
                    val ceiling = if (trusted) Long.MAX_VALUE else maxOf(now, (stampOf[id] ?: 0L) + 1)
                    times[id] = maxOf(times[id] ?: 0L, minOf(t, ceiling))
                }
                val merged = capTombstones(loadDeletedSpendingIds() + incomingTomb, times)
                prefs.putString(KEY_DELETED_SPENDINGS, JSONArray(merged).toString())
                val kept = merged.toSet()
                saveDeletedAt(times.filterKeys { it in kept })
            }
            // **받은 전체 삭제 시각도 지금을 넘지 못한다**(27.52.0). 시계가 앞선 기기의 전체 삭제나 조작된 백업의 미래 값을
            // 그대로 받으면, 그 시각 전에 고친 지출이 병합할 때마다 모든 기기에서 지워지고 값은 max 로만 합쳐져 되돌릴 수 없었다.
            // 지금으로 자르면 이번 병합을 끝으로 풀리고, 자른 값이 다음 올리기로 원격의 미래 값도 대신한다.
            markSpendingsCleared(o.optLong(KEY_SPENDINGS_CLEARED_AT, 0L).let { if (trusted) it else minOf(it, now) })
            val tomb = loadDeletedSpendingIds()
            val deletedAt = loadDeletedAt()
            val clearedAt = loadSpendingsClearedAt()
            if (o.has(KEY_SPENDINGS) || tomb.isNotEmpty() || clearedAt > 0) {
                val byId = LinkedHashMap<String, JSONObject>()
                // 깨진 로컬 · 원격 기록은 건너뛴다 — 예전엔 예외 하나에 병합이 중간에서 멈춰 이후 키가 전부 빠졌다.
                prefs.getString(KEY_SPENDINGS, null)?.let { localRaw ->
                    val local = runCatching { JSONArray(localRaw) }.getOrNull() ?: JSONArray()
                    for (i in 0 until local.length()) {
                        val obj = local.optJSONObject(i) ?: continue
                        val id = obj.optString("id").ifBlank { null } ?: continue
                        byId[id] = obj
                    }
                }
                if (o.has(KEY_SPENDINGS)) {
                    val incoming = o.optJSONArray(KEY_SPENDINGS) ?: JSONArray()
                    for (i in 0 until incoming.length()) {
                        val obj = incoming.optJSONObject(i) ?: continue
                        val id = obj.optString("id").ifBlank { null } ?: continue
                        // 같은 id 는 **더 최신 쪽**이 남는다(updatedAt). 둘 다 모르면(0) 예전처럼 원격 우선.
                        val local = byId[id]
                        if (local == null || obj.optLong("updatedAt", 0L) >= local.optLong("updatedAt", 0L)) byId[id] = obj
                    }
                }
                val result = JSONArray()
                byId.forEach { (id, obj) ->
                    // clearedAt == 0 이면 전체 삭제를 한 적이 없다 — updatedAt 이 없는(0) 옛 기록까지 버리면 안 된다.
                    // ponytail: 기기 시계 비교라 시계가 한참 느린 기기에서 삭제 직후 추가한 건은 같이 버려질 수 있다 — 서버 시각을 쓰려면 문서 구조 변경이 필요하다.
                    val updatedAt = obj.optLong("updatedAt", 0L)
                    // 삭제 시각을 알면 그 뒤에 고친 것(백업 복원)은 살린다. 모르면(옛 tombstone) 지운다.
                    val deleted = id in tomb && deletedAt[id].let { it == null || updatedAt <= it }
                    if (!deleted && (clearedAt == 0L || updatedAt > clearedAt)) result.put(obj)
                }
                prefs.putString(KEY_SPENDINGS, result.toString())
            }
        }
        // 통째로 덮는 키는 **수정 시각이 늦은 쪽**이 이긴다([stamp]). 같으면(둘 다 모르는 0 포함) 예전처럼
        // 들어오는 쪽. 로컬이 더 최근이면 받지 않는다 — 예전엔 pull 이 방금 이 기기에서 바꾼 예산을 되돌렸다.
        val inMeta = o.optJSONObject(KEY_META)
        val meta = loadMeta()
        fun wins(key: String): Boolean {
            val incoming = inMeta?.optLong(key, 0L) ?: 0L
            if (incoming < (meta[key] ?: 0L)) return false
            if (incoming > 0) meta[key] = incoming
            return true
        }
        step { if (o.has(KEY_BUDGET) && wins(KEY_BUDGET)) prefs.putLong(KEY_BUDGET, o.getLong(KEY_BUDGET)) }
        step { if (o.has(KEY_BUDGET_GAMES) && wins(KEY_BUDGET_GAMES)) prefs.putString(KEY_BUDGET_GAMES, o.getJSONObject(KEY_BUDGET_GAMES).toString()) }
        step { if (o.has(KEY_MY_GAMES) && wins(KEY_MY_GAMES)) prefs.putString(KEY_MY_GAMES, o.getString(KEY_MY_GAMES)) }
        if (wins(KEY_PROFILE_NAME)) {
            step { if (o.has(KEY_PROFILE_NAME)) prefs.putString(KEY_PROFILE_NAME, o.getString(KEY_PROFILE_NAME)) }
            step { if (o.has(KEY_PROFILE_EMAIL)) prefs.putString(KEY_PROFILE_EMAIL, o.getString(KEY_PROFILE_EMAIL)) }
        }
        // 토큰 키는 스냅샷에서 의도적으로 제외 — 구버전 클라우드/백업에 토큰이 남아 있어도 가져오지 않는다.
        if (wins(KEY_HOYO_GI)) {
            step { if (o.has(KEY_HOYO_GI)) prefs.putString(KEY_HOYO_GI, o.getString(KEY_HOYO_GI)) }
            step { if (o.has(KEY_HOYO_HSR)) prefs.putString(KEY_HOYO_HSR, o.getString(KEY_HOYO_HSR)) }
            step { if (o.has(KEY_HOYO_ZZZ)) prefs.putString(KEY_HOYO_ZZZ, o.getString(KEY_HOYO_ZZZ)) }
        }
        hoyolabCache = null   // 스냅샷이 UID 를 덮어썼을 수 있다 — 다음 읽기에서 다시 만든다
        if (o.has(KEY_ACCENT) && wins(KEY_ACCENT)) step {
            prefs.putInt(KEY_ACCENT, o.getInt(KEY_ACCENT))
            // 스냅샷이 어느 팔레트 기준인지도 함께 옮긴다.
            //  · 새 스냅샷: 기준이 실려 있다 → 변환하지 않는다(이미 변환된 값이다).
            //  · 옛 스냅샷(27.43.x 이하): 키가 없어 0 → 다음 loadAccentIndex 가 변환한다.
            // 이 줄이 없으면 왕복할 때마다 변환이 덧걸려 색이 밀린다(틸 → 머스터드 → …).
            // 두 기기가 서로의 스냅샷을 계속 '변경'으로 보고 끝없이 밀어 올리는 원인이기도 하다.
            prefs.putInt(KEY_ACCENT_VER, o.optInt(KEY_ACCENT_VER, 0))
        }
        if (wins(KEY_ENKA_GI)) {
            step { if (o.has(KEY_ENKA_GI)) prefs.putString(KEY_ENKA_GI, o.getString(KEY_ENKA_GI)) }
            step { if (o.has(KEY_ENKA_HSR)) prefs.putString(KEY_ENKA_HSR, o.getString(KEY_ENKA_HSR)) }
        }
        // 출석은 **아직 못 올린 로컬 기록이 있으면 받지 않는다.**
        //
        // 자동 출석은 백그라운드에서 돌면서 저장소에만 쓴다 — 그때는 화면도 푸시도 없다. 다음에 앱을
        // 열면 pull 이 먼저 도는데, 원격 스냅샷은 출석하기 **전**의 것이라 그대로 받으면 오늘 출석이
        // 지워진다. 알림으로는 "출석해 뒀다" 고 해 놓고 앱은 다시 출석하라는 화면을 띄웠다
        // (2026-09-21 iOS 제보). 여기서 건너뛰면 곧이어 도는 push 가 로컬을 올려 양쪽이 맞는다.
        //
        // 합집합으로 병합하지 않는 이유: 출석은 화면에서 **해제**할 수 있다(`toggleAttendance`).
        // 합치면 방금 푼 체크가 옛 스냅샷에서 되살아난다.
        //
        // 대신 **날짜 단위**로 가른다([mergeAttendance]) — 이 기기가 고치고 못 올린 날짜만 지키고 나머지는 받는다.
        val keepMine = keepUnpushedAttendance && prefs.getBoolean(KEY_ATTENDANCE_DIRTY, false)
        if (o.has(KEY_ATTENDANCE)) step {
            val inObj = o.getJSONObject(KEY_ATTENDANCE)
            if (!keepMine) prefs.putString(KEY_ATTENDANCE, inObj.toString())
            else {
                val incoming = buildMap {
                    inObj.keys().forEach { day ->
                        val arr = inObj.optJSONArray(day) ?: return@forEach
                        put(day, (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }.toSet())
                    }
                }
                writeAttendance(mergeAttendance(incoming))
            }
        }
        step { if (o.has(KEY_PITY) && wins(KEY_PITY)) prefs.putString(KEY_PITY, o.getJSONObject(KEY_PITY).toString()) }
        step { if (o.has(KEY_EVENT_CHECKS) && wins(KEY_EVENT_CHECKS)) prefs.putString(KEY_EVENT_CHECKS, o.getJSONArray(KEY_EVENT_CHECKS).toString()) }
        step { importGacha(o) }
        step { if (o.has(KEY_HOME_CARDS)) prefs.putString(KEY_HOME_CARDS, o.getJSONArray(KEY_HOME_CARDS).toString()) }
        saveMeta(meta)
        // 교환한 코드는 **합집합 병합**(덮어쓰기 금지) — 오래된/빈 스냅샷이 로컬 '받음'을 되돌리지 않도록(받음은 단조 증가).
        if (o.has(KEY_REDEEMED)) step {
            val arr = o.getJSONArray(KEY_REDEEMED)
            val incoming = (0 until arr.length()).map { arr.getString(it) }
            val merged = loadRedeemedCodes() + incoming
            prefs.putString(KEY_REDEEMED, JSONArray(merged.toList()).toString())
        }
        // 최고 스트릭·배지는 **단조 증가**로 병합(스냅샷이 로컬 기록을 되돌리지 않도록).
        step { if (o.has(KEY_BEST_NOSPEND)) prefs.putInt(KEY_BEST_NOSPEND, maxOf(loadBestNoSpend(), o.getInt(KEY_BEST_NOSPEND))) }
        if (o.has(KEY_BADGES)) step {
            val arr = o.getJSONArray(KEY_BADGES)
            val incoming = (0 until arr.length()).map { arr.getString(it) }
            prefs.putString(KEY_BADGES, JSONArray((loadEarnedBadges() + incoming).toList()).toString())
        }
    }

    /**
     * 가챠 기록 병합 — **id 합집합**. 예전엔 통째로 덮어써서 한 기기에서 가져온 기록이 다른 기기의
     * push 한 번에 사라졌다. 전체 삭제는 [KEY_GACHA_CLEARED_AT] 가 늦은 쪽의 목록을 그대로 쓴다.
     */
    private fun importGacha(o: JSONObject) {
        // 미래 시각은 지금으로 자른다 — 그대로 받으면 그 시각까지 이 기기의 새 기록이 계속 밀린다.
        val inCleared = minOf(o.optLong(KEY_GACHA_CLEARED_AT, 0L), currentTimeMillis())
        val localCleared = prefs.getLong(KEY_GACHA_CLEARED_AT, 0L)
        val incoming = o.optJSONArray(KEY_GACHA)
        when {
            // 들어오는 쪽이 더 나중에 비웠다 → 그쪽 목록이 정본(비운 뒤 새로 가져온 것만 들어 있다).
            inCleared > localCleared -> {
                prefs.putString(KEY_GACHA, (incoming ?: JSONArray()).toString())
                prefs.putLong(KEY_GACHA_CLEARED_AT, inCleared)
            }
            // 이 기기가 더 나중에 비웠다 → 원격의 옛 기록을 받지 않는다.
            // ponytail: 원격이 비우기 전 모르고 새로 가져온 기록도 같이 빠진다 — 가져온 시각을 기록마다 두면 가를 수 있다.
            localCleared > inCleared -> Unit
            incoming != null -> {
                val local = prefs.getString(KEY_GACHA, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
                prefs.putString(KEY_GACHA, unionGacha(local, incoming).toString())
            }
        }
    }

    private companion object {
        const val KEY_PITY = "pity"
        const val KEY_EVENT_CHECKS = "event_checks"
        const val KEY_REDEEMED = "redeemed_codes"
        const val KEY_UNUSABLE = "unusable_codes" // 로컬 전용(스냅샷 제외) — loadUnusableCodes 주석 참고
        const val KEY_READ_ALERTS = "read_alerts"
        const val KEY_DISMISSED_ALERTS = "dismissed_alerts"
        const val KEY_SPENDINGS = "spendings"
        /** 지출 배열이 통째로 깨졌을 때 원본을 남겨 두는 자리(복구용). 스냅샷 · 동기화 대상이 아니다. */
        const val KEY_SPENDINGS_CORRUPT = "spendings_corrupt_backup"
        const val KEY_SPENDINGS_CLEARED_AT = "spendings_cleared_at"
        const val KEY_DELETED_AT = "deleted_spendings_at"
        const val KEY_META = "sync_meta"
        const val KEY_GACHA_CLEARED_AT = "gacha_cleared_at"
        /** [stamp] 로 수정 시각을 적는 키 — 묶음은 대표 키 하나로 적는다(프로필 · 게임 UID · Enka UID). */
        /**
         * **스냅샷에 싣는 키의 표** — 내보내기 순서 그대로(27.52.0).
         *
         * 한 칸은 ① 키 ② 어떻게 싣는가 ③ 수정 시각을 함께 보는 묶음의 대표 키([stampedBy]) ④ 백업 파일 판별에 쓰는가.
         * 내보내기([exportSnapshot]) · 수정 시각 목록([SYNC_META_KEYS]) · 백업 판별([BACKUP_MARKER_KEYS])이 이 표에서 나온다.
         * 가져오기([importSnapshot])는 키마다 합치는 규칙이 달라 손으로 적혀 있다 — 표와 어긋나면
         * `GatchaRepositorySnapshotTest` 의 왕복 테스트가 잡는다(내보낸 키가 전부 가져와지는지).
         *
         * ⚠️ 순서를 바꾸면 스냅샷의 바이트가 달라진다. 중복 올리기 생략이 바이트 비교라 한 번 더 올라갈 뿐이지만,
         * 이유 없이 바꾸지는 말 것. 토큰(ltuid · ltoken · cookieToken · webCookie)은 **여기에 넣지 않는다** — 암호화 저장소 전용이다.
         */
        private class SnapKey(
            val key: String,
            val stampedBy: String? = null,
            val backupMarker: Boolean = false,
            val write: (GatchaRepository, JSONObject) -> Unit,
        )
        private fun arr(key: String, stampedBy: String? = null, marker: Boolean = false) =
            SnapKey(key, stampedBy, marker) { r, o -> r.putStoredArray(o, key) }
        private fun obj(key: String, stampedBy: String? = null, marker: Boolean = false) =
            SnapKey(key, stampedBy, marker) { r, o -> r.putStoredObject(o, key) }
        private fun str(key: String, stampedBy: String? = null) =
            SnapKey(key, stampedBy) { r, o -> r.putStoredString(o, key) }

        private val SNAPSHOT_KEYS: List<SnapKey> by lazy {
            listOf(
                arr(KEY_SPENDINGS, marker = true),
                arr(KEY_DELETED_SPENDINGS),
                SnapKey(KEY_SPENDINGS_CLEARED_AT) { r, o -> r.loadSpendingsClearedAt().takeIf { it > 0 }?.let { o.put(KEY_SPENDINGS_CLEARED_AT, it) } },
                obj(KEY_DELETED_AT),
                obj(KEY_META, marker = true),
                SnapKey(KEY_GACHA_CLEARED_AT) { r, o -> r.prefs.getLong(KEY_GACHA_CLEARED_AT, 0L).takeIf { it > 0 }?.let { o.put(KEY_GACHA_CLEARED_AT, it) } },
                SnapKey(KEY_BUDGET, stampedBy = KEY_BUDGET, backupMarker = true) { r, o -> o.put(KEY_BUDGET, r.loadBudget()) },
                obj(KEY_BUDGET_GAMES, stampedBy = KEY_BUDGET_GAMES),
                str(KEY_PROFILE_NAME, stampedBy = KEY_PROFILE_NAME),
                str(KEY_MY_GAMES, stampedBy = KEY_MY_GAMES),
                str(KEY_PROFILE_EMAIL, stampedBy = KEY_PROFILE_NAME),
                // 게임 UID 만 싣는다 — 토큰이 아니므로 기기 간 동기화에 필요.
                str(KEY_HOYO_GI, stampedBy = KEY_HOYO_GI),
                str(KEY_HOYO_HSR, stampedBy = KEY_HOYO_GI),
                str(KEY_HOYO_ZZZ, stampedBy = KEY_HOYO_GI),
                // 강조색은 **값과 기준을 함께** 내보낸다. loadAccentIndex 가 돌려주는 값은 이미 현재
                // 팔레트로 옮겨진 값이라, 받는 쪽이 기준을 모르면 변환을 한 번 더 걸어 색이 밀린다.
                SnapKey(KEY_ACCENT, stampedBy = KEY_ACCENT) { r, o -> o.put(KEY_ACCENT, r.loadAccentIndex()) },
                SnapKey(KEY_ACCENT_VER, stampedBy = KEY_ACCENT) { _, o -> o.put(KEY_ACCENT_VER, ACCENT_PALETTE_VER) },
                str(KEY_ENKA_GI, stampedBy = KEY_ENKA_GI),
                str(KEY_ENKA_HSR, stampedBy = KEY_ENKA_GI),
                obj(KEY_ATTENDANCE, marker = true),
                obj(KEY_PITY, stampedBy = KEY_PITY, marker = true),
                arr(KEY_EVENT_CHECKS, stampedBy = KEY_EVENT_CHECKS),
                arr(KEY_GACHA, marker = true),
                arr(KEY_HOME_CARDS, marker = true),
                arr(KEY_REDEEMED),
                SnapKey(KEY_BEST_NOSPEND) { r, o -> o.put(KEY_BEST_NOSPEND, r.loadBestNoSpend()) },
                arr(KEY_BADGES, marker = true),
            )
        }

        /** 스냅샷에 실리는 키 전부(순서 그대로) — 테스트가 내보내기 · 가져오기의 어긋남을 잡는 데 쓴다. */
        internal val SNAPSHOT_KEY_NAMES: List<String> get() = SNAPSHOT_KEYS.map { it.key }

        /** 통째로 덮는 키의 수정 시각 묶음 — 묶음 안의 키는 같은 시각으로 이기고 진다(이름 · 이메일, 게임 UID 셋). */
        val SYNC_META_KEYS: List<String> get() = SNAPSHOT_KEYS.mapNotNull { it.stampedBy }.distinct()
        const val DELETED_SPENDINGS_MAX = 2000
        /** 삭제 기록을 들고 있는 기간 — 이보다 오래된 것은 정리한다([capTombstones]). */
        const val DELETED_SPENDINGS_MAX_AGE_MS = 365L * 24 * 60 * 60 * 1000
        /** 시각 없는 삭제 기록을 백업 복원이 이기게 할 때 적는 「가장 이른 시각」([stampRestoredTombstones]). */
        private const val RESTORED_AT = 1L
        /** 아직 클라우드에 못 올린 변경이 있다는 표시 — 로컬 전용([markUnsynced]). */
        private const val KEY_UNSYNCED_AT = "sync_unsynced_at"
        /** 백업 파일이라면 하나쯤은 들어 있는 키 — 하나도 없으면 다른 종류의 파일이다([importBackupJson]). */
        private val BACKUP_MARKER_KEYS: List<String> get() = SNAPSHOT_KEYS.filter { it.backupMarker }.map { it.key }
        const val KEY_DELETED_SPENDINGS = "deleted_spendings" // 삭제된 지출 id tombstone(합집합 병합 방어 — 삭제 전파용)
        const val KEY_BUDGET = "budget"
        const val KEY_BUDGET_GAMES = "budget_games"
        const val KEY_MY_GAMES = "my_games"
        const val KEY_PROFILE_NAME = "profile_name"
        const val KEY_PROFILE_EMAIL = "profile_email"
        const val KEY_HOYO_LTUID = "hoyo_ltuid"
        const val KEY_HOYO_LTOKEN = "hoyo_ltoken"
        const val KEY_HOYO_GI = "hoyo_gi"
        const val KEY_HOYO_HSR = "hoyo_hsr"
        const val KEY_HOYO_ZZZ = "hoyo_zzz"
        const val KEY_HOYO_COOKIETOKEN = "hoyo_cookietoken"
        const val KEY_HOYO_WEBCOOKIE = "hoyo_webcookie"
        const val KEY_ACCENT = "accent_index"

        /** 저장된 인덱스가 어느 팔레트 기준인지 — 0=27.43.x 이하(옛 10색), 2=27.50.0 색조 균등 10색 */
        const val KEY_ACCENT_VER = "accent_palette_ver"
        private const val ACCENT_PALETTE_VER = 2

        /** 강조색을 한 번도 고르지 않은 상태 — 0 은 실제 인덱스라 미설정 표시로 쓸 수 없다. */
        private const val UNSET_ACCENT = -1
        const val KEY_ATTENDANCE = "attendance"

        /** 로컬 출석이 클라우드보다 앞선다는 표시(로컬 전용 — 스냅샷에 싣지 않는다). */
        const val KEY_ATTENDANCE_DIRTY = "attendance_dirty"
        /** 못 올린 출석의 날짜 목록(로컬 전용 — 스냅샷에 싣지 않는다). */
        const val KEY_ATTENDANCE_DIRTY_DAYS = "attendance_dirty_days"
        const val KEY_ATTENDANCE_CORRUPT = "attendance_corrupt"
        const val KEY_ENKA_GI = "enka_gi"
        const val KEY_ENKA_HSR = "enka_hsr"
        /**
         * 로컬 전용(클라우드 스냅샷 비포함).
         *
         * ⚠️ [EnkaChar] 계열에 **필드를 추가하면 키를 올린다.** 기본값이 있어 역직렬화는 성공하지만
         * 옛 캐시에는 값이 없어 화면이 빈 채로 뜬다 — 무기 아이콘을 추가했을 때 실제로 그랬다
         * (Android 는 캐시가 만료돼 보이고 iOS 는 안 보이는 상태로 갈렸다). 키를 바꾸면 한 번 버려진다.
         */
        // v3 — 무기 특성(traitDesc)에 한때 **무기 소개문**이 저장됐다. 코드를 고쳐도 캐시에 남은
        //      값이 계속 화면에 떠서 한 번 더 버린다.
        // v4 — EnkaChar.camp 추가.
        // v5 — 스타레일 HoYoLAB 유물 setName 에 **조각 이름**이 저장돼 세트별 묶음이 안 됐다(12/1). 한 번 버린다.
        const val KEY_ENKA_CACHE = "enka_cache_v5"
        const val KEY_BANNERS = "active_banners"  // 로컬 전용(픽업 마감 알림 점검 캐시)
        const val KEY_COMBAT = "combat_modes"     // 로컬 전용(전투 시즌 마감 알림 점검 캐시)
        const val KEY_COMBAT_CLEAR = "combat_clears" // 로컬 전용(엔드 콘텐츠 클리어 편성 캐시)
        const val KEY_HOYO_GACHA = "hoyo_gacha_records" // 로컬 전용(HoYoLAB 뽑기 기록 캐시 — 백업 · 동기화 제외). 옛 한 덩어리 키 — 지금은 뒤에 `_hsr` · `_zzz` 를 붙인 게임별 키
        const val KEY_NOTES = "live_notes"        // 로컬 전용(재화 가득참 예약 알림 계산 캐시)
        const val KEY_CHAR_CAMPS = "char_camps"   // 로컬 전용(도감에서 받은 캐릭터 소속)
        const val KEY_EVENTS = "game_events"      // 로컬 전용(홈 '이번주 일정' 즉시 표출 캐시)
        const val KEY_CHALLENGES = "game_challenges" // 로컬 전용(홈 '이번주 일정' 즉시 표출 캐시)
        const val KEY_NEWS = "game_news"          // 로컬 전용(홈 '게임 소식' 즉시 표출 캐시)

        /** 공지 캐시 상한 — 홈 카드 3건 + 게임 정보 목록 첫 화면을 덮으면 충분하다. */
        private const val NEWS_CACHE_MAX = 30
        /** 공지 요약 캐시 길이 — 목록 카드에 보이는 만큼만(본문 전문은 상세에서 따로 받는다). */
        private const val NEWS_SUMMARY_MAX = 200
        const val KEY_TASK_LOG = "task_logs"      // 로컬 전용(일일·주간 숙제 완주율 관측 기록)
        const val KEY_KEYSTAT_OVERRIDE = "keystat_override"  // 캐릭터별 유효옵션 직접 설정
        const val KEY_GACHA = "gacha_records"
        const val KEY_HOME_CARDS = "home_cards"
        const val KEY_BEST_NOSPEND = "best_nospend"    // 최고 무지출 스트릭(일)
        const val KEY_BADGES = "badges"                // 획득 절약 배지 id 집합

        // 클라우드 섹션 분리 — 스냅샷 키를 유저정보/지출/게임정보로 분배(토큰·read_alerts 는 스냅샷 비포함).
    }
}
