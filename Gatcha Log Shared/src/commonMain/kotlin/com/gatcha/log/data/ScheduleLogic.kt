package com.gatcha.log.data

import com.gatcha.log.util.currentTimeMillis

/**
 * 통합 게임 일정 — 패치(픽업 페이즈)·진행 이벤트·정기 콘텐츠를 하나의 모델로 합쳐 날짜순 정렬.
 *
 * 원래 GL_Android(ui/game/GameSchedule.kt)와 GL_IOS(Screens/GameInfo/GameInfoView.swift)에
 * 같은 로직이 각각 구현돼 있었다(전반/후반 페이즈 판정·버전 묶음 포함). 판정 규칙이 갈리면
 * 두 플랫폼이 서로 다른 일정을 보여주므로 계산은 여기 commonMain 하나로 둔다.
 *
 * 색은 Compose Color / SwiftUI Color 를 쓸 수 없어 ARGB Long 으로만 전달하고,
 * 각 UI 레이어가 toColor() / Color(argb64:) 로 변환한다.
 */

/** 일정 한 줄. [target] 은 정렬 기준(밀리초) — 패치=페이즈 종료, 이벤트·콘텐츠=종료. */
data class ScheduleEntry(
    val gameKey: String,
    val gameShort: String,
    /** 게임 대표색 ARGB(0xAARRGGBB). */
    val colorArgb: Long,
    val kind: String,        // "패치" | "이벤트" | "콘텐츠"
    val title: String,
    val sub: String,
    val target: Long,
    /** 패치 시작 여부(라벨·날짜 접두 분기). */
    val isStart: Boolean,
    /** 이 줄이 픽업 페이즈 종료일 때 그 페이즈의 픽업들(타임라인 칩용). 그 외엔 빈 목록. */
    val pickups: List<GachaBanner> = emptyList(),
    /** 이벤트·콘텐츠 줄의 보상 목록 항목. 비면 [sub] 글자로 보여 준다. 픽업 줄은 늘 빈 목록. */
    val rewardItems: List<RewardItem> = emptyList(),
    /** 이벤트 · 콘텐츠의 시작 시각(0 = 모름). 상세 시트 기간 · 「기간 미정」 줄의 「… 시작」. 픽업 줄은 0. */
    val startMillis: Long = 0L,
    /** 상세 시트 설명([GameEvent.description]). 콘텐츠 · 픽업은 빈 값. */
    val description: String = "",
    /** 상세 시트 이미지([GameEvent.imageUrl]). 콘텐츠 · 픽업은 빈 값. */
    val imageUrl: String = "",
) {
    /** 남은 달력 날 수([DateUtil.daysLeft]). 음수면 지남. */
    fun dDay(nowMillis: Long = currentTimeMillis()): Int = DateUtil.daysLeft(target, nowMillis)

    /** 종료 미정(target 0) — 「기간 미정」 섹션 줄([ScheduleLogic.undatedEntries]). */
    val isEndUnknown: Boolean get() = target <= 0L
}

/**
 * 타임라인의 하루 — 같은 날 끝나는 일정을 묶는다.
 * 상세 페이지가 '버전 축'이 아니라 '마감 날짜 축'으로 읽히도록 하는 단위.
 */
data class ScheduleDay(
    val month: Int,
    val day: Int,
    val weekdayKo: String,
    val dDay: Int,
    val entries: List<ScheduleEntry>,
) {
    /** 마감 임박 강조(빨강) — D-3 이내. 나머지는 눌러서 임박한 것만 튀게 한다. */
    val urgent: Boolean get() = dDay in 0..3
}

/** 섹션 진입 카드의 게임 한 줄 — "원신  v6.7 · 콜롬비나 외 1   D-15". */
data class GameScheduleLine(
    val gameKey: String,
    val shortName: String,
    val colorArgb: Long,
    /** "v6.7 · 콜롬비나 외 1" (버전 없으면 이름만). */
    val summary: String,
    /**
     * 진행 중 대표 픽업의 **얼굴** — 진입 카드가 이름 대신 초상으로 보여 준다.
     *
     * [summary] 와 같은 그룹에서 뽑되 무기는 빠진다(얼굴이 목적이라 [GachaBanner.type] 이
     * character 인 것만 남긴다 — 다만 무기뿐인 그룹이면 그거라도 준다). 픽업이 없는 게임은 빈 목록이다.
     * 몇 장까지 그릴지는 화면이 정한다(카드 폭이 좁아 보통 2~3장).
     */
    val faces: List<GachaBanner> = emptyList(),
    /** "콜롬비나 외 1" — [summary] 에서 버전을 뺀 이름만. 초상 옆에 붙인다. */
    val pickupNames: String = "",
    /** "D-15" / 24시간 안쪽이면 "6시간" · "40분" / "종료 미정". */
    val remainLabel: String,
    val urgent: Boolean,
    /** 콜라보 픽업이 진행 중이면 true — 한 줄에 콜라보 뱃지를 붙인다. */
    val hasCollab: Boolean,
    /** 대표 픽업 그룹의 버전("6.7") — 없으면 빈 값(일정 건수 줄 · 버전 없는 배너). 12/1 C안 부제용. */
    val version: String = "",
) {
    /** 게임 줄 부제 — "원신 v7.2", 버전이 없으면 게임 이름만(12/1 C안). */
    val subLabel: String get() = if (version.isBlank()) shortName else "$shortName v$version"
}

/** 상세 페이지 상단 요약 3칸. */
data class ScheduleSummary(
    val weekDeadlines: Int,
    val activePickups: Int,
    val extras: Int,
)

/** 일정 원천 3종 묶음 — 게임 드롭다운으로 거른 결과([ScheduleLogic.sourcesFor]). */
data class ScheduleSources(
    val banners: List<GachaBanner>,
    val events: List<GameEvent>,
    val challenges: List<GameChallenge>,
)

/** 버전 단위 묶음 — (게임, 버전) 하나당 카드 한 장. */
data class VersionGroup(
    val game: Game,
    val version: String,
    val pickups: List<GachaBanner>,
    /** 카드 정렬 기준 = 픽업 종료 중 가장 이른 값. */
    val nearestEnd: Long,
    /** 버전 시작일 = 픽업 시작 중 가장 이른 값(0 제외). */
    val start: Long,
    /** 버전 종료일 = 픽업 종료 중 가장 늦은 값. */
    val end: Long,
) {
    /** 종료일이 있는 픽업이 하나도 없음(전부 종료 미공지) — D-day·진행바를 못 그린다. */
    val isEndUnknown: Boolean get() = nearestEnd <= 0L

    /** 카드 헤더의 남은 시간 표기 — 전부 종료 미정이면 "종료 미정". */
    fun remainLabel(nowMillis: Long = currentTimeMillis()): String =
        if (isEndUnknown) "종료 미정" else dhLabel(nearestEnd, nowMillis)
}

object ScheduleLogic {

    /** 일정 종류별 배지 색(ARGB) — 양 플랫폼 동일 팔레트. */
    fun kindColorArgb(kind: String): Long = when (kind) {
        "패치" -> 0xFF6C8AE4
        "이벤트" -> 0xFFE0A93B
        else -> 0xFF2BB673
    }

    /**
     * 픽업 페이즈·이벤트·정기 콘텐츠를 합쳐 임박순 정렬.
     *
     * ennead 가 버전 종료 시각을 주지 않아 '버전' 대신 '픽업 페이즈'(종료일 그룹) 기준으로 끊고,
     * 한 버전에 페이즈가 2개 이상이면 순서대로 전반/후반, 1개뿐이면 최신 버전=전반(후반 미게시)
     * / 이전 버전=후반(전반 종료됨)으로 판정한다.
     */
    fun buildSchedule(
        banners: List<GachaBanner>,
        events: List<GameEvent>,
        challenges: List<GameChallenge>,
    ): List<ScheduleEntry> {
        val out = mutableListOf<ScheduleEntry>()
        // ① 픽업 페이즈
        for (game in GameData.games) {
            // ⚠️ `enneadKey` 로 거르지 않는다. 젠존제는 전용 경로([EnneadApi.fetchZzz])로 받아서
            // 그 키가 없는데, 여기서 걸러지는 바람에 **배너가 들어와도 픽업 줄이 안 생겼다.**
            // 배너 유무는 바로 아래에서 판단하므로 이 조건은 이중 방어였고, 실제로는 누락만 만들었다.
            // 종료 미정 픽업은 '픽업 종료' 일정 줄을 만들 수 없다(날짜가 없음) → 페이즈 계산에서 제외.
            val gb = banners.filter { it.game == game.displayName && !it.isEndUnknown }
            if (gb.isEmpty()) continue
            pickupPhases(gb).forEach { ph ->
                // **누가 끝나는지**를 부제에 적는다. 예전엔 비워 두고 픽업 목록을 `pickups` 로만
                // 실어 보냈는데(타임라인 칩용), 일정 줄에는 "v6.6 전반 픽업 종료"만 남아
                // 정작 무엇을 놓치는지 알 수 없었다 — 픽업은 캐릭터가 곧 내용이다.
                // 제목은 API 배너 이름 그대로([pickupTitle]) — 전반/후반은 앱의 추측이라 일정 제목에선 뺐다.
                out += ScheduleEntry(
                    game.key, game.shortName, game.color, "패치", pickupTitle(ph.banners),
                    pickupNames(ph.banners), ph.endMillis, false, ph.banners,
                )
            }
        }
        // 종료 미정(0)은 뺀다 — 0 이 정렬 맨 앞 · 요약 · 게임 줄을 흐린다([undatedEntries] 로 따로, 12/01).
        // ② 진행 중인 이벤트
        for (ev in events) if (ev.endMillis > 0L) out += eventEntry(ev)
        // ③ 정기 콘텐츠
        for (ch in challenges) if (ch.endMillis > 0L) out += challengeEntry(ch)
        return out.sortedBy { it.target }
    }

    private fun eventEntry(ev: GameEvent): ScheduleEntry {
        val g = GameData.byNameOrNull(ev.game)
        return ScheduleEntry(
            g?.key ?: ev.game, g?.shortName ?: ev.game, ev.gameColor, "이벤트", ev.name, ev.reward, ev.endMillis, false,
            rewardItems = ev.rewardItems, startMillis = ev.startMillis, description = ev.description, imageUrl = ev.imageUrl,
        )
    }

    private fun challengeEntry(ch: GameChallenge): ScheduleEntry {
        val g = GameData.byNameOrNull(ch.game)
        return ScheduleEntry(
            g?.key ?: ch.game, g?.shortName ?: ch.game, ch.gameColor, "콘텐츠", ch.name, ch.reward, ch.endMillis, false,
            rewardItems = ch.rewardItems, startMillis = ch.startMillis,
        )
    }

    /**
     * 종료 미정(end 0) 이벤트 · 콘텐츠 — 주간 보드에 못 올려 「기간 미정」 섹션에 따로 둔다(12/01). [undatedPickups] 와 같은 자리의 함수.
     * 정렬: [GameData.games] 게임 순 → 같은 게임 안에서는 시작 최근 순, 시작 0 은 뒤. 요약 · 주 건수 · 홈에는 넣지 않는다.
     */
    fun undatedEntries(events: List<GameEvent>, challenges: List<GameChallenge>): List<ScheduleEntry> {
        val order = GameData.games.map { it.key }
        return (events.filter { it.endMillis <= 0L }.map(::eventEntry) + challenges.filter { it.endMillis <= 0L }.map(::challengeEntry))
            .sortedWith(
                compareBy<ScheduleEntry>({ order.indexOf(it.gameKey).let { i -> if (i < 0) order.size else i } })
                    .thenBy { it.startMillis <= 0L }
                    .thenByDescending { it.startMillis },
            )
    }

    // ── 상세 페이지: 마감 날짜 타임라인 ──────────────────────────────────────
    // 버전 카드를 쌓던 기존 구성은 같은 정보를 '버전'과 '종류' 두 축으로 훑게 만들었다.
    // 마감일 하나로 묶으면 "다음에 뭐가 끝나지?"에 한 번에 답할 수 있다.

    /**
     * 일정을 **끝나는 날짜별**로 묶어 임박순 정렬. 이미 지난 항목은 버린다.
     * 종료 미정 픽업은 날짜가 없어 여기 못 들어간다 — [undatedPickups] 로 따로 뽑아 상단에 고정한다.
     */
    fun buildDays(entries: List<ScheduleEntry>, nowMillis: Long = currentTimeMillis()): List<ScheduleDay> =
        entries.filter { it.target > 0 }
            .groupBy { DateUtil.dayKey(it.target) }
            .map { (_, list) ->
                val head = list.minByOrNull { it.target }!!
                ScheduleDay(
                    month = DateUtil.month(head.target),
                    day = DateUtil.dayOfMonth(head.target),
                    weekdayKo = DateUtil.weekdayKo(head.target),
                    dDay = head.dDay(nowMillis),
                    entries = list.sortedWith(compareBy({ it.kind != "패치" }, { it.target })), // 픽업 먼저
                )
            }
            .filter { it.dDay >= 0 }
            .sortedWith(compareBy({ it.dDay }, { it.month }, { it.day }))

    /** 종료 시각이 미공지라 타임라인에 올릴 수 없는 픽업(콜라보 등). 상단 고정 카드용. */
    fun undatedPickups(banners: List<GachaBanner>): List<GachaBanner> =
        banners.filter { it.isEndUnknown }

    // ── 상세 페이지: 게임 드롭다운 ──────────────────────────────────────────
    // 요약 3칸 · 주간 보드 · 콜라보가 **같은 거른 원천**에서 나오도록 거르기를 여기 한 곳에 둔다.

    /**
     * 원천 3종을 [gameKey] 게임 것만 남긴다. "all" 이면 그대로.
     * 이벤트 · 콘텐츠의 게임 키는 [buildSchedule] 과 같은 규칙(모르는 이름은 이름 그대로)으로 잡는다.
     */
    fun sourcesFor(
        banners: List<GachaBanner>,
        events: List<GameEvent>,
        challenges: List<GameChallenge>,
        gameKey: String,
    ): ScheduleSources {
        if (gameKey == "all") return ScheduleSources(banners, events, challenges)
        val name = GameData.games.firstOrNull { it.key == gameKey }?.displayName
        return ScheduleSources(
            banners.filter { it.game == name },
            events.filter { gameKeyOf(it.game) == gameKey },
            challenges.filter { gameKeyOf(it.game) == gameKey },
        )
    }

    private fun gameKeyOf(game: String): String = GameData.byNameOrNull(game)?.key ?: game

    /**
     * 드롭다운에 올릴 게임 — 일정이 있는 게임만, [GameData.games] 순서. 맨 앞 「전체」는 화면이 붙인다.
     *
     * 「일정이 있다」 = 주간 보드([buildWeeks]) 안에 줄이 있거나(시작 줄 포함) 종료 미정 픽업이 있다.
     * 주 수는 화면과 같은 [scheduleWeekCount](앞 4주 + 그 뒤 일정이 있는 주만), 종료 미정 이벤트 · 콘텐츠([undatedEntries])도 든다(12/01).
     * [selected] 게임은 새로고침 뒤 0건이 돼도 남긴다 — 고른 항목이 메뉴에서 사라지면 지금 무엇에 걸려 있는지 못 읽는다.
     * 일정 있는 게임이 둘 미만이고 「전체」를 보고 있으면 **빈 목록** — 화면은 알약을 숨긴다.
     */
    fun scheduleGames(
        banners: List<GachaBanner>,
        events: List<GameEvent>,
        challenges: List<GameChallenge>,
        selected: String,
        nowMillis: Long = currentTimeMillis(),
    ): List<Game> {
        val entries = buildSchedule(banners, events, challenges) + buildStartEntries(banners, nowMillis)
        val keys = buildWeeks(entries, nowMillis, scheduleWeekCount(entries, nowMillis)).flatMap { w -> w.entries.map { it.gameKey } }.toSet() +
            undatedPickups(banners).mapNotNull { GameData.byNameOrNull(it.game)?.key } +
            undatedEntries(events, challenges).map { it.gameKey }
        if (keys.size < 2 && selected == "all") return emptyList()
        return GameData.games.filter { it.key in keys || it.key == selected }
    }

    /**
     * 고른 게임의 일정이 0건인가 — 그때 화면은 4주 빈 주 대신 안내 한 줄 + 「전체 보기」를 둔다.
     * 「전체」는 늘 false 다(빈 주를 그대로 보여 준다 — [buildWeeks]).
     * [undatedEntries] 는 종료 미정 이벤트 · 콘텐츠 — 있으면 「기간 미정」 섹션이 서므로 0건이 아니다(12/01).
     */
    fun isSelectedEmpty(
        gameKey: String,
        weeks: List<ScheduleWeek>,
        undated: List<GachaBanner>,
        undatedEntries: List<ScheduleEntry> = emptyList(),
    ): Boolean =
        gameKey != "all" && undated.isEmpty() && undatedEntries.isEmpty() && weeks.all { it.entries.isEmpty() }

    /** 상세 페이지 상단 요약 3칸 — 이번 주 마감 / 진행 중 픽업 / 이벤트·콘텐츠. */
    fun summarize(
        banners: List<GachaBanner>,
        entries: List<ScheduleEntry>,
        nowMillis: Long = currentTimeMillis(),
    ): ScheduleSummary {
        // 「이번 주」는 주간 보드([buildWeeks])와 같은 일~토 달력 주다. 예전엔 "지금부터 7×24시간"이라 보드에서
        // 「다음 주」에 있는 항목이 「이번 주 마감」에 들어갔고, 픽업 **시작** 줄까지 마감으로 셌다(27.52.0).
        val weekEnd = DateUtil.startOfDayPlus(DateUtil.startOfWeek(nowMillis), 7)
        return ScheduleSummary(
            weekDeadlines = entries.count { !it.isStart && it.target >= nowMillis && it.target < weekEnd },
            // 아직 시작하지 않은 픽업은 「진행 중」이 아니다. 시작 시각을 모르면(0) 진행 중으로 본다.
            activePickups = banners.count { it.startMillis <= nowMillis },
            extras = entries.count { it.kind != "패치" },
        )
    }

    // ── 섹션 진입 카드: 게임 한 줄 ──────────────────────────────────────────

    /**
     * 게임당 한 줄 요약. 진행 중인 픽업이 없는 게임은 줄 자체를 만들지 않는다
     * (젠레스는 상류에 픽업 데이터가 없어 항상 빠진다).
     * 요약은 **가장 임박한 버전 그룹** 기준 — 그 버전의 캐릭터 픽업 이름 + "외 N".
     */
    fun gameLines(
        banners: List<GachaBanner>,
        entries: List<ScheduleEntry>,
        nowMillis: Long = currentTimeMillis(),
    ): List<GameScheduleLine> =
        GameData.games.mapNotNull { game ->
            val groups = buildVersionGroups(banners, game.key)
            // 요약은 일반 픽업 기준 — 콜라보는 뱃지로 따로 알리므로 이름 수에 섞지 않는다.
            // (콜라보만 진행 중인 게임이면 그거라도 보여준다.)
            val lead = regularGroups(groups).firstOrNull() ?: groups.firstOrNull()
            val named = lead?.pickups?.filter { it.type != "weapon" }?.ifEmpty { lead.pickups }
            val head = named?.firstOrNull()?.name
            // 픽업이 없는 게임은 **일정 건수로 요약한다** — 예전엔 여기서 걸러내 행 자체가 없었다.
            // 젠존제는 픽업 배너 기능을 뺐다(27.30.x).
            // 그런데 이벤트·도전은 있어서, 일정이 있는데도 목록에서 게임이 통째로 빠져 보였다.
            if (lead == null || head == null) return@mapNotNull scheduleOnlyLine(game, entries, nowMillis)
            val more = named.size - 1
            val who = if (more > 0) "$head 외 $more" else head
            GameScheduleLine(
                gameKey = game.key,
                shortName = game.shortName,
                colorArgb = game.color,
                summary = if (lead.version.isBlank()) who else "v${lead.version} · $who",
                faces = named,
                pickupNames = who,
                remainLabel = if (lead.isEndUnknown) "종료 미정" else remainLabelOf(lead.nearestEnd, nowMillis),
                urgent = !lead.isEndUnknown && dDayOf(lead.nearestEnd, nowMillis) in 0..3,
                hasCollab = groups.any { g -> g.pickups.any { isCollabBanner(it) } },
                version = lead.version,
            )
        }

    /**
     * 픽업이 없는 게임의 한 줄 — 남은 일정을 종류별로 세어 요약한다("이벤트 3 · 콘텐츠 1").
     * 예정된 게 하나도 없으면 null(빈 줄을 만들지 않는다).
     */
    private fun scheduleOnlyLine(
        game: Game,
        entries: List<ScheduleEntry>,
        nowMillis: Long,
    ): GameScheduleLine? {
        val mine = entries.filter { it.gameKey == game.key && it.target > nowMillis }
        if (mine.isEmpty()) return null
        val counts = mine.groupingBy { it.kind }.eachCount()
        val summary = counts.entries.joinToString(" · ") { (kind, n) -> "$kind $n" }
        val nearest = mine.minOf { it.target }
        val d = maxOf(0, dDayOf(nearest, nowMillis))
        return GameScheduleLine(
            gameKey = game.key,
            shortName = game.shortName,
            colorArgb = game.color,
            summary = summary,
            remainLabel = remainLabelOf(nearest, nowMillis),
            urgent = d in 0..3,
            hasCollab = false,
        )
    }

    private fun dDayOf(target: Long, nowMillis: Long): Int = DateUtil.daysLeft(target, nowMillis)

    /**
     * 진입 카드 줄의 잔여 표기 — **24시간이 안 남았으면 시간으로**("6시간", 1시간 미만은 "40분" — [dhLabel]), 그 밖은 "D-N".
     * 예전엔 마감 당일에 "D-0" 만 떠서 오늘 몇 시간 남았는지 알 수 없었다(10/13).
     */
    private fun remainLabelOf(target: Long, nowMillis: Long): String =
        if (target - nowMillis in 1 until DAY_MILLIS) dhLabel(target, nowMillis)
        else "D-${maxOf(0, dDayOf(target, nowMillis))}"

    /**
     * 픽업 배너 — "all"이면 전체, 게임 키를 주면 그 게임만. 종료 임박순.
     * 종료 미정(0)은 임박도를 알 수 없으니 맨 뒤로 — 안 그러면 0 이 가장 이른 값이라 제일 위로 올라온다.
     */
    fun filteredPickups(banners: List<GachaBanner>, filter: String): List<GachaBanner> {
        val list = if (filter == "all") banners
        else GameData.games.firstOrNull { it.key == filter }?.let { g -> banners.filter { it.game == g.displayName } } ?: emptyList()
        return list.sortedWith(compareBy({ it.isEndUnknown }, { it.endMillis }))
    }

    /**
     * 필터 적용 픽업을 (게임, 버전)으로 묶어 임박순 정렬. 버전이 비면 게임명만.
     * 종료 미정 픽업은 nearestEnd/end 집계에서 빼고(0 이 최솟값이 되어 정렬을 흐트러뜨림),
     * 그룹 전체가 미정이면 nearestEnd=0 으로 두고 맨 뒤에 배치한다.
     */
    fun buildVersionGroups(banners: List<GachaBanner>, filter: String): List<VersionGroup> =
        filteredPickups(banners, filter)
            .groupBy { it.game to it.version }
            .mapNotNull { (key, list) ->
                val game = GameData.byNameOrNull(key.first) ?: return@mapNotNull null
                val dated = list.filter { !it.isEndUnknown }
                VersionGroup(
                    game, key.second,
                    list.sortedWith(compareBy({ it.isEndUnknown }, { it.endMillis })),
                    nearestEnd = dated.minOfOrNull { it.endMillis } ?: 0L,
                    start = list.filter { it.startMillis > 0 }.minOfOrNull { it.startMillis } ?: 0L,
                    end = dated.maxOfOrNull { it.endMillis } ?: 0L,
                )
            }
            .sortedWith(compareBy({ it.nearestEnd <= 0L }, { it.nearestEnd }))

    /** 콜라보 픽업이 포함된 버전 그룹(별도 섹션으로 분리 표시). */
    fun collabGroups(groups: List<VersionGroup>): List<VersionGroup> =
        groups.mapNotNull { g -> regroup(g, collabPickupsOf(g)) }

    /**
     * 콜라보를 제외한 일반 버전 그룹.
     * 콜라보가 낀 버전이라도 **나머지 일반 픽업은 그대로 남긴다** — 예전엔 그룹을 통째로 빼서
     * 스타레일 4.4 처럼 콜라보와 일반 픽업이 같은 버전이면 일반 픽업(스파키·히메코 등)이
     * 일정 섹션에서 사라졌다.
     */
    fun regularGroups(groups: List<VersionGroup>): List<VersionGroup> =
        groups.mapNotNull { g ->
            val collab = collabPickupsOf(g).toSet()
            regroup(g, g.pickups.filterNot { it in collab })
        }

    /**
     * 그룹 안에서 콜라보에 속하는 픽업만.
     *
     * 이름 화이트리스트([isCollabBanner])는 캐릭터만 잡으므로, **같은 페이즈(시작·종료가 같은)**
     * 픽업까지 함께 묶는다 — 콜라보 전용 무기/광추는 이름에 캐릭터명이 안 들어가기 때문이다.
     * 예: 스타레일 4.4 Fate 콜라보 — ennead 응답(2026-08-06 확인) 기준 **뽑기 배너는 토오사카 린·길가메시
     * 2명**이고, 전용 광추 2종(고요히 빛나는 불티·보이는 것이 곧 나)이 같은 시작·종료를 공유한다.
     * 세이버·아처는 배너가 아니라 이벤트 보상이라 여기 안 들어온다 — 화이트리스트에 이름이 있어도
     * 매칭할 배너 자체가 없다. 즉 **묶이는 단위는 캐릭터 수가 아니라 페이즈**다.
     */
    private fun collabPickupsOf(g: VersionGroup): List<GachaBanner> {
        val phases = g.pickups.filter { isCollabBanner(it) }
            .map { Triple(it.game, it.startMillis, it.endMillis) }
            .toSet()
        if (phases.isEmpty()) return emptyList()
        return g.pickups.filter { Triple(it.game, it.startMillis, it.endMillis) in phases }
    }

    /** 픽업 부분집합으로 그룹을 다시 만든다(날짜 집계도 그 부분집합 기준). 비면 null. */
    private fun regroup(g: VersionGroup, picks: List<GachaBanner>): VersionGroup? {
        if (picks.isEmpty()) return null
        val dated = picks.filter { !it.isEndUnknown }
        return g.copy(
            pickups = picks,
            nearestEnd = dated.minOfOrNull { it.endMillis } ?: 0L,
            start = picks.filter { it.startMillis > 0 }.minOfOrNull { it.startMillis } ?: 0L,
            end = dated.maxOfOrNull { it.endMillis } ?: 0L,
        )
    }
}

// ════════════════════════════════════════════════════════════════════════════
// 일정 탭 2.0 — 주간 보드
//
// 기존 일정 탭은 **끝나는 것만** 마감 순으로 늘어놓았다. 그런데 다음 픽업이 언제 *시작*하는지가
// 저축·천장 관리의 기준이고, `GachaBanner.startMillis` 는 모델에 있는데 일정만 쓰지 않았다.
// 여기서는 시작·마감을 한 축에 얹고 **주 단위**로 끊는다 —
// 가챠 운영이 주간 리셋·주 단위 이벤트로 돌아가서, "이번 주에 뭘 해야 하나"가 실제 질문이다.
// ════════════════════════════════════════════════════════════════════════════

/**
 * 픽업 줄의 부제 — 5성을 뺀 픽업 대상(API 순서, 중복 제거)을 **종류별 한 줄씩**.
 * 예: "4성 캐릭터  디오나 · 파루잔 · 중운\n4성 무기  새순 · 페보니우스 대검"(젠레스는 "A급 에이전트").
 * 5성은 줄의 초상이 보여 주므로 뺀다. 한 줄에 다 이어 붙였더니 캐릭터와 무기가 섞여 읽기 어려웠다(10/1).
 * [GachaBanner.lineup] 이 없는 항목(옛 캐시)은 줄을 만들지 않는다.
 */
fun pickupNames(pickups: List<GachaBanner>): String =
    pickups.groupBy { it.type == "weapon" }.entries.sortedBy { it.key }   // 캐릭터 → 무기
        .mapNotNull { (weapon, list) ->
            val names = list.flatMap { it.lineup }.filter { it.isNotBlank() }.distinct()
            if (names.isEmpty()) return@mapNotNull null
            val game = list.first().game
            "${pickupBadgeLabel(game, weapon, topGrade = false)}  ${names.joinToString(" · ")}"
        }
        .joinToString("\n")

/** 보상 목록을 접었을 때 보이는 항목 수 — 이보다 많으면 「N개 더 보기」로 접는다(두 열 × 두 줄). */
const val REWARD_COLLAPSED_COUNT = 4

/** 4성 박스 하나 — 이름과 아이콘(없으면 빈 문자열). */
data class LineupItem(val name: String, val iconUrl: String)

/** 픽업 줄의 4성 묶음 — 종류(캐릭터 · 무기)마다 하나. [label] 은 왼쪽 뱃지 글자("4성 캐릭터" · 젠레스 "A급 에이전트"). */
data class LineupGroup(val weapon: Boolean, val label: String, val items: List<LineupItem>)

/**
 * 픽업 줄의 4성 박스 — [pickupNames] 와 같은 대상(5성 제외, API 순서, 중복 제거)을 종류별로 묶는다(캐릭터 → 무기).
 *
 * **아이콘을 하나도 못 받았으면 빈 목록**이다(옛 캐시 — [GachaBanner.lineupIcons] 가 없다). 그때 화면은
 * 박스 대신 예전처럼 글자 부제([ScheduleEntry.sub])를 보여 준다. 일부만 비면 박스는 세우고 그 칸만 실루엣.
 */
fun pickupLineup(pickups: List<GachaBanner>): List<LineupGroup> {
    val groups = pickups.groupBy { it.type == "weapon" }.entries.sortedBy { it.key }
        .mapNotNull { (weapon, list) ->
            val items = list
                .flatMap { b -> b.lineup.mapIndexed { i, n -> LineupItem(n, b.lineupIcons.getOrElse(i) { "" }) } }
                .filter { it.name.isNotBlank() }
                .distinctBy { it.name }
            if (items.isEmpty()) return@mapNotNull null
            LineupGroup(weapon, pickupBadgeLabel(list.first().game, weapon, topGrade = false), items)
        }
    return if (groups.any { g -> g.items.any { it.iconUrl.isNotBlank() } }) groups else emptyList()
}

/**
 * 픽업 줄 왼쪽 **등급 뱃지**의 글자 — 등급 + 종류의 인게임 명칭(10/13).
 * "5성 캐릭터" · "4성 무기" · "5성 광추"(스타레일) · 젠레스는 "S급 에이전트" · "A급 W-엔진".
 * [topGrade] 가 true 면 5성(S급), false 면 4성(A급). 글자 부제([pickupNames])의 줄 머리도 같은 말을 쓴다.
 */
fun pickupBadgeLabel(game: String, weapon: Boolean, topGrade: Boolean): String {
    val key = GameData.byNameOrNull(game)?.key
    val grade = when {
        key == "zzz" -> if (topGrade) "S급" else "A급"
        else -> if (topGrade) "5성" else "4성"
    }
    val kind = when {
        !weapon -> if (key == "zzz") "에이전트" else "캐릭터"
        key == "hsr" -> "광추"
        key == "zzz" -> "W-엔진"
        else -> "무기"
    }
    return "$grade $kind"
}

/**
 * 픽업 줄의 제목 — 버전 + API 배너 이름(중복 제거, " · "). 예: "v7.1 캐릭터 기원 · 무기 기원".
 * 시작/종료는 행의 표식([ScheduleMark], "시작까지"/"종료까지")이 가르므로 접미어를 붙이지 않는다.
 * 배너 이름이 하나도 없으면(옛 캐시·수동 JSON) "픽업".
 */
fun pickupTitle(pickups: List<GachaBanner>): String {
    val v = pickups.firstOrNull { it.version.isNotBlank() }?.version.orEmpty()
    val names = pickups.map { it.bannerName }.filter { it.isNotBlank() }.distinct()
        .joinToString(" · ").ifBlank { "픽업" }
    return if (v.isBlank()) names else "v$v $names"
}

/** 일정 한 줄의 표식 — 시작과 마감을 가른다. */
enum class ScheduleMark { START, END }

/** 주간 보드의 한 칸(하루). 그리드는 일~토 7칸 고정. */
data class WeekDay(
    val millis: Long,
    val day: Int,
    val weekdayKo: String,
    val isToday: Boolean,
    /** 지난 날 — 흐리게. */
    val isPast: Boolean,
    /** 그날 있는 일정의 게임색(중복 제거, 최대 3개). 칸이 작아 점으로만 표시한다. */
    val dotColors: List<Long>,
)

/** 한 주 묶음 — 7칸 그리드 + 그 주 항목 목록. */
data class ScheduleWeek(
    /** "이번 주" · "다음 주" · "8월 25일 주" · 올해가 아니면 "2099년 1월 4일 주". */
    val label: String,
    val rangeLabel: String,
    val startMillis: Long,
    val days: List<WeekDay>,
    val entries: List<ScheduleEntry>,
)

/**
 * 픽업 **시작** 일정. 기존 [ScheduleLogic.buildSchedule] 은 종료만 모은다.
 *
 * 같은 게임·같은 시작일 픽업은 한 줄로 묶는다 — 페이즈마다 캐릭터가 둘씩이면
 * 줄이 두 배가 되어 주간 목록이 금세 넘친다.
 */
fun buildStartEntries(banners: List<GachaBanner>, nowMillis: Long = currentTimeMillis()): List<ScheduleEntry> =
    banners.filter { it.startMillis > nowMillis }
        .groupBy { it.game to it.startMillis }
        .mapNotNull { (key, list) ->
            val game = GameData.byNameOrNull(key.first) ?: return@mapNotNull null
            // 종료 줄과 같은 규칙([pickupTitle]) — API 배너 이름 그대로라 시작·종료 줄이 같은 이름으로 읽힌다.
            ScheduleEntry(
                gameKey = game.key,
                gameShort = game.shortName,
                colorArgb = game.color,
                kind = "패치",
                title = pickupTitle(list),
                sub = pickupNames(list),
                target = key.second,
                isStart = true,
                pickups = list,
            )
        }

/**
 * 픽업 페이즈 하나 — 같은 날 끝나는 픽업 묶음.
 *
 * ennead 가 버전 종료 시각을 주지 않아 '버전'이 아니라 **종료일**로 끊는다.
 */
data class PickupPhase(
    /** "전반" · "후반" · "3페이즈". */
    val label: String,
    val version: String,
    /** 이 페이즈 픽업들의 가장 이른 시작(0 이면 모름). */
    val startMillis: Long,
    val endMillis: Long,
    val banners: List<GachaBanner>,
) {
    /** "v6.6 후반 픽업 종료" 처럼 버전·페이즈를 앞에 붙인 제목. */
    fun title(suffix: String): String =
        if (version.isBlank()) "$label $suffix" else "v$version $label $suffix"
}

/**
 * 한 게임의 픽업을 **페이즈로 끊고 전반/후반 이름을 붙인다.**
 *
 * 한 버전에 페이즈가 2개 이상이면 순서대로 전반/후반, 1개뿐이면 최신 버전 = 전반(후반 미게시)
 * / 이전 버전 = 후반(전반 종료됨)으로 본다.
 *
 * 시작 줄과 종료 줄이 **같은 판정**을 쓰도록 여기 한 곳에 둔다 — 예전엔 종료 줄에만 라벨이
 * 있어서, 같은 페이즈인데 시작은 "v6.6 픽업 시작", 종료는 "v6.6 후반 픽업 종료" 로 갈렸다.
 *
 * @param gameBanners 한 게임의 배너 중 **종료일이 있는 것만**(종료 미정은 페이즈를 못 만든다).
 */
fun pickupPhases(gameBanners: List<GachaBanner>): List<PickupPhase> {
    val phases = gameBanners.groupBy { it.endMillis }.entries.sortedBy { it.key }   // 종료일 오름차순
    val versions = phases.map { it.value.firstOrNull()?.version ?: "" }
    val lastVersion = versions.lastOrNull()
    val totalByVer = versions.groupingBy { it }.eachCount()
    val seen = mutableMapOf<String, Int>()
    return phases.mapIndexed { idx, ph ->
        val v = versions[idx]
        val pos = seen[v] ?: 0
        seen[v] = pos + 1
        val label = when {
            (totalByVer[v] ?: 1) >= 2 -> if (pos == 0) "전반" else if (pos == 1) "후반" else "${pos + 1}페이즈"
            v == lastVersion -> "전반"
            else -> "후반"
        }
        PickupPhase(
            label = label,
            version = v,
            startMillis = ph.value.filter { it.startMillis > 0 }.minOfOrNull { it.startMillis } ?: 0L,
            endMillis = ph.key,
            banners = ph.value,
        )
    }
}

/**
 * 이 줄이 시작인가 마감인가. 화면은 이 값으로 ▲▼ 를 고른다.
 *
 * 확장 함수가 아니라 **일반 함수**다 — 확장으로 두면 Swift 쪽 이름이 안정적으로 잡히지 않는다.
 */
fun scheduleMarkOf(entry: ScheduleEntry): ScheduleMark =
    if (entry.isStart) ScheduleMark.START else ScheduleMark.END

/** Kotlin 호출부용 짧은 형태. */
fun ScheduleEntry.mark(): ScheduleMark = scheduleMarkOf(this)

/** 주간 보드에서 **빈 주도 그리는** 앞쪽 주 수 — 그 뒤로는 일정이 있는 주만 잇는다(12/01). */
private const val FIXED_WEEKS = 4

/**
 * 주간 보드 주 수 — **앞 4주 + 그 뒤 일정이 있는 주 수**(12/01). [buildWeeks] 에 그대로 넘긴다.
 * 지난 항목과 종료 미정(0)은 세지 않는다. 먼 종료일(예 2099)이 와도 빈 주를 세지 않아 계산량이 일정 개수에 비례한다.
 */
fun scheduleWeekCount(entries: List<ScheduleEntry>, nowMillis: Long = currentTimeMillis()): Int =
    FIXED_WEEKS + laterWeekStarts(entries, nowMillis).size

/** 앞 [FIXED_WEEKS] 주 뒤에서 일정이 있는 주의 시작(일요일 자정), 오름차순. */
private fun laterWeekStarts(entries: List<ScheduleEntry>, nowMillis: Long): List<Long> {
    val from = DateUtil.startOfDayPlus(DateUtil.startOfWeek(nowMillis), FIXED_WEEKS * 7)
    return entries.filter { it.target >= from }.map { DateUtil.startOfWeek(it.target) }.distinct().sorted()
}

/**
 * 일정 상세 시트의 게임 · 기간 줄 — "원신 · 11/27 04:00 ~ 12/07 03:59"(12/01).
 * 한쪽만 0 이면 그쪽 「미정」, **둘 다 0 이면 기간을 빼고 게임 이름만**.
 */
fun scheduleSheetMeta(entry: ScheduleEntry): String {
    if (entry.startMillis <= 0L && entry.target <= 0L) return entry.gameShort
    fun at(millis: Long) = if (millis > 0L) DateUtil.shortDateTime(millis) else "미정"
    return "${entry.gameShort} · ${at(entry.startMillis)} ~ ${at(entry.target)}"
}

/**
 * 일정을 **주 단위**로 끊는다. 일~토, 오늘이 든 주부터 [weeks] 주.
 *
 * 앞 4주([FIXED_WEEKS])는 지난 항목을 버리되 **주 자체는 남긴다** — 이번 주에 아무것도 없다는 사실도 정보다
 * (빈 주가 안 보이면 "언제 한가한가"를 알 수 없다). 그 뒤 `weeks - 4` 주는 **일정이 있는 주만** 이어 붙인다 —
 * 사이 빈 주는 그리지 않는다(12/01). 주 수는 [scheduleWeekCount] 로 구한다.
 */
fun buildWeeks(
    entries: List<ScheduleEntry>,
    nowMillis: Long = currentTimeMillis(),
    weeks: Int = 4,
): List<ScheduleWeek> {
    val today = DateUtil.startOfDay(nowMillis)
    val first = DateUtil.startOfWeek(nowMillis)
    val n = weeks.coerceAtLeast(1)
    // 주 · 날의 경계는 날짜로 더한다([DateUtil.startOfDayPlus]) — 24시간을 더하면 서머타임 주에 칸이 겹친다.
    val starts = (0 until minOf(n, FIXED_WEEKS)).map { DateUtil.startOfDayPlus(first, it * 7) } +
        laterWeekStarts(entries, nowMillis).take((n - FIXED_WEEKS).coerceAtLeast(0))
    val byWeek = entries.filter { it.target >= today }.groupBy { DateUtil.startOfWeek(it.target) }
    return starts.mapIndexed { w, ws ->
        val lastDay = DateUtil.startOfDayPlus(ws, 6)
        val inWeek = byWeek[ws].orEmpty().sortedBy { it.target }
        ScheduleWeek(
            label = when (w) {
                0 -> "이번 주"
                1 -> "다음 주"
                // 올해가 아닌 주(주 시작일 기준)는 연도를 붙인다 — 「2099년 1월 4일 주」(12/01).
                else -> (if (DateUtil.year(ws) != DateUtil.year(nowMillis)) "${DateUtil.year(ws)}년 " else "") +
                    "${DateUtil.month(ws)}월 ${DateUtil.dayOfMonth(ws)}일 주"
            },
            rangeLabel = "${DateUtil.month(ws)}/${DateUtil.dayOfMonth(ws)} – " +
                "${DateUtil.month(lastDay)}/${DateUtil.dayOfMonth(lastDay)}",
            startMillis = ws,
            days = (0 until 7).map { d ->
                val dm = DateUtil.startOfDayPlus(ws, d)
                val dayEntries = inWeek.filter { DateUtil.dayKey(it.target) == DateUtil.dayKey(dm) }
                WeekDay(
                    millis = dm,
                    day = DateUtil.dayOfMonth(dm),
                    weekdayKo = DateUtil.weekdayKo(dm),
                    isToday = DateUtil.dayKey(dm) == DateUtil.dayKey(nowMillis),
                    isPast = dm < today,
                    dotColors = dayEntries.map { it.colorArgb }.distinct().take(3),
                )
            },
            entries = inWeek,
        )
    }
}
