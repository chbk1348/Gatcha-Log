package com.gatcha.log.data

import com.gatcha.log.data.api.HoyolabApi

/**
 * **엔드 콘텐츠를 어떤 캐릭터로 깼는지** — 층·간별 편성 기록.
 *
 * [CombatMode] 가 "몇 별인가"만 다루는 요약이라면, 이쪽은 그 안을 펼친 상세다.
 * 데이터는 새로 받아오는 게 아니다 — 나선 비경·혼돈의 기억 응답에 **이미 층마다 투입 캐릭터가
 * 들어 있는데** 지금까지 별 개수만 뽑고 버렸다([HoyolabApi.getCombat]). 그걸 살려서 쓴다.
 *
 * HoYoLAB 은 캐릭터 **이름을 주지 않는다**(id·아이콘·레벨뿐). 이름은 보유 캐릭터 캐시에서
 * id 로 찾아 채우고, 없으면 아이콘만 보여준다 — 아이콘만으로도 누군지 알아볼 수 있다.
 */

/** 한 판에 투입된 캐릭터 1명. */
data class CombatAvatar(
    val id: Int,
    /** 보유 캐릭터 캐시에서 찾은 이름. 못 찾으면 빈 문자열(아이콘만 표시). */
    val name: String = "",
    val iconUrl: String = "",
    val level: Int = 0,
    val rarity: Int = 0,
    /** 젠레스 뱅부 — 편성 끝에 작게 붙이고, 주력 · 등장 횟수에는 넣지 않는다. */
    val isBuddy: Boolean = false,
)

/**
 * 층(간) 하나의 클리어 기록.
 *
 * 나선 비경·혼돈의 기억은 한 층을 **전반/후반 두 편성**으로 나눠 싸운다([firstHalf]·[secondHalf]).
 * 환상극처럼 한 편성뿐인 모드는 [firstHalf] 만 채운다.
 */
data class CombatRoom(
    val name: String,
    val stars: Int = 0,
    val maxStars: Int = 0,
    /** 클리어 시각·점수 등 보조 표기. 비어 있을 수 있다. */
    val detail: String = "",
    /** 별 대신 쓰는 평가(시유 방어전 "S"). 비어 있지 않으면 화면은 별 칩 자리에 평가 칩을 그린다. */
    val rating: String = "",
    val firstHalf: List<CombatAvatar> = emptyList(),
    val secondHalf: List<CombatAvatar> = emptyList(),
    /** 두 편성의 칩 이름 — 화폐전쟁은 "앞줄" · "뒷줄"(27.60.0). */
    val firstLabel: String = "전반",
    val secondLabel: String = "후반",
) {
    /** 편성이 하나도 안 잡힌 층 — 목록에서 뺀다(안 깬 층까지 줄줄이 나오면 화면만 길어진다). */
    val isEmpty: Boolean get() = firstHalf.isEmpty() && secondHalf.isEmpty()
}

/** 모드 하나의 한 시즌치 클리어 상세. */
data class CombatClear(
    val game: String,
    /** 모드 공식 KR 명칭 — [CombatMode.name] 과 같은 값을 쓴다(화면에서 짝지어 보여주려고). */
    val mode: String,
    /** 시즌명. API 가 안 주면 빈 문자열. */
    val season: String = "",
    /** 이번 시즌인가(false = 지난 시즌). */
    val current: Boolean = true,
    val rooms: List<CombatRoom> = emptyList(),
    /**
     * 시즌 총합 만점 — 층 목록만으로는 알 수 없을 때(안 깬 층은 목록에 없다) API 쪽이 아는 값을 싣는다.
     * 0 이면 모름 → [CombatClearLogic.summary] 가 층 만점을 더해 쓴다.
     */
    val maxTotal: Int = 0,
    /**
     * 별 대신 쓰는 시즌 요약(시유 방어전 "S+ · 120,234 / 150,000점"). 비어 있지 않으면 화면은 ★ 요약 대신
     * 이걸 그리고 진행 막대는 그리지 않는다.
     * 첫 「 · 」 앞이 값(V), 뒤가 부가(X)다 — [CombatClearLogic.value] 가 나눈다(27.60.0 엔드콘텐츠).
     */
    val scoreLabel: String = "",
    /** 층 목록 아래 안내 한 줄(예: 편성 상세가 안 오는 층). 비어 있으면 안 그린다. */
    val note: String = "",
    /** 마지막 기록 시각(ms) — 히어로 보조 줄의 「마지막 기록」. 나선 비경만 안다. 0 이면 모름(안 그린다). */
    val lastMillis: Long = 0L,
) {
    val gameColor: Long get() = GameData.colorFor(game)

    /**
     * 편성이 잡힌 층이 하나라도 있는가. false 인데 [note] 가 있으면 **'기록 없음' 자리표**다 —
     * 받아 왔지만 편성이 없는 기간이고, 화면은 층 목록 대신 그 한 줄을 그린다.
     */
    val hasLineup: Boolean get() = rooms.any { !it.isEmpty }

    /** 이 시즌에 한 번이라도 투입된 캐릭터 — 등장 횟수 많은 순. 상단 요약용. */
    val roster: List<CombatAvatar>
        get() = rooms
            .flatMap { it.firstHalf + it.secondHalf }
            .filterNot { it.isBuddy }
            .groupBy { it.id }
            .entries
            .sortedWith(compareByDescending<Map.Entry<Int, List<CombatAvatar>>> { it.value.size }.thenBy { it.key })
            .map { it.value.first() }

    /** 캐릭터별 등장 횟수(id → 판 수). '이 시즌 주력'을 보여줄 때 쓴다. */
    val usage: Map<Int, Int>
        get() = rooms.flatMap { it.firstHalf + it.secondHalf }.filterNot { it.isBuddy }.groupingBy { it.id }.eachCount()
}

/**
 * 모드 하나의 이번/지난 시즌 묶음 — **화면은 모드당 카드 하나**로 그린다.
 *
 * 예전엔 시즌마다 카드를 따로 냈다. 그러면 같은 모드가 두 번 나와 목록이 두 배로 길어지고,
 * 지난 기록이 이번 기록과 같은 무게로 보였다. 지난 시즌은 카드 안에 접어 둔다.
 */
data class CombatModeClears(
    val game: String,
    val mode: String,
    val current: CombatClear?,
    val previous: CombatClear?,
) {
    val gameColor: Long get() = GameData.colorFor(game)
    val gameShort: String get() = GameData.byNameOrNull(game)?.shortName ?: game
    /** 펼칠 지난 기록이 있는가. */
    val hasPrevious: Boolean get() = previous?.hasLineup == true

    /**
     * 편성이 한 건도 없는 모드의 안내 한 줄("이번 기간에는 도전하지 않았어요"). 편성이 있으면 빈 문자열.
     * 비어 있지 않으면 화면은 접기 · 층 목록 없이 **제목 + 이 한 줄**만 그린다.
     */
    val emptyNote: String get() = (current ?: previous)?.takeIf { !it.hasLineup }?.note.orEmpty()
}

object CombatClearLogic {

    /**
     * 캐릭터 이름을 보유 캐릭터 캐시에서 채운다.
     *
     * HoYoLAB 전투 응답에는 이름이 없고 [EnkaChar] 쪽에는 있다 — 같은 게임 안에서는 **같은
     * 캐릭터 id**를 쓰므로 id 로 이어붙일 수 있다. 캐시에 없는 캐릭터(미보유·최근 미갱신)는 그대로 둔다.
     *
     * ⚠️ **맵은 반드시 게임별로 나눠 받는다.** id 공간이 게임마다 독립이라 스타레일 1xxx 와
     * 젠레스 1xxx 가 정면으로 겹친다. 예전엔 세 게임 이름을 하나의 id 맵으로 합쳐 넘겼고,
     * 그 바람에 스타레일 「달리아」 자리에 젠레스 「이블린」이 찍혔다(아이콘은 맞고 이름만 틀려서
     * 더 알아채기 어려웠다).
     *
     * @param namesByGame 게임 키([Game.key]) → (캐릭터 id → 이름)
     */
    fun withNames(clears: List<CombatClear>, namesByGame: Map<String, Map<Int, String>>): List<CombatClear> {
        if (namesByGame.isEmpty()) return clears
        return clears.map { c ->
            // CombatClear.game 은 표시명이라 키로 바꿔 찾는다. 모르는 게임이면 이름을 채우지 않는다
            // — 다른 게임 맵으로 대신 채우느니 아이콘만 두는 편이 낫다.
            val names = GameData.byNameOrNull(c.game)?.let { namesByGame[it.key] } ?: return@map c
            if (names.isEmpty()) return@map c
            fun fill(list: List<CombatAvatar>) = list.map { a ->
                if (a.name.isNotBlank()) a else names[a.id]?.let { a.copy(name = it) } ?: a
            }
            c.copy(rooms = c.rooms.map { r -> r.copy(firstHalf = fill(r.firstHalf), secondHalf = fill(r.secondHalf)) })
        }
    }

    /** 게임+모드로 묶어 화면 순서대로 — 같은 모드의 이번/지난 시즌이 붙어 있게 한다. */
    fun grouped(clears: List<CombatClear>): List<CombatClear> =
        clears.filter { it.hasLineup || it.note.isNotBlank() }   // 자리표('기록 없음')는 남긴다
            .sortedWith(compareBy({ it.game }, { it.mode }, { !it.current }))

    /**
     * 모드당 하나로 묶는다 — 카드가 시즌 수만큼 늘어나지 않게.
     *
     * 게임 순서는 [GameData] 정의 순(원신 → 스타레일)을 따른다. 알파벳/가나다 정렬을 쓰면
     * 게임 정보 탭의 다른 목록과 순서가 어긋나 같은 화면인데 배치가 달라 보인다.
     * 게임 안에서는 편성이 있는 모드(이번 · 지난 시즌 중 하나라도) 먼저, 그 안은 [MODE_ORDER] 고정 순서,
     * 표에 없는 모드는 맨 뒤 가나다(11/29) — 첫 칩이 기본 선택이라 미도전 모드가 먼저 열리지 않게.
     */
    /** 모드 칩 고정 순서 — 원신 · 스타레일 · 젠레스 차례(게임은 따로 정렬하므로 한 줄로 둔다). */
    private val MODE_ORDER = listOf(
        "나선 비경", "현실 속 환상극", "지맥 제압전",
        "혼돈의 기억", "허구 이야기", "종말의 환영", "이상 중재", "화폐전쟁",
        "시유 방어전", "임계 시뮬레이션", "모의 세계 섬멸전",
    )

    /** 별이 아니라 평가 · 점수([CombatClear.scoreLabel])로 매기는 모드 — 점수가 비어도 「★0」으로 그리지 않는다. */
    private val SCORE_MODES = setOf("시유 방어전", "지맥 제압전", "임계 시뮬레이션", "화폐전쟁")

    fun byMode(clears: List<CombatClear>): List<CombatModeClears> {
        val gameOrder = GameData.games.map { it.displayName }
        return clears
            .groupBy { it.game to it.mode }
            .mapNotNull { (key, list) ->
                val real = list.filter { it.hasLineup }
                if (real.isNotEmpty()) {
                    // 편성이 한 시즌이라도 있으면 예전 그대로 — 빈 시즌의 자리표는 버린다
                    // (이번 시즌 미도전이면 지난 시즌을 바로 보여 주는 규칙이 그대로 선다).
                    return@mapNotNull CombatModeClears(
                        game = key.first,
                        mode = key.second,
                        current = real.firstOrNull { it.current },
                        previous = real.firstOrNull { !it.current },
                    )
                }
                // 편성이 한 건도 없는 모드 — 말없이 빼면 게임째 목록에서 사라져 고장처럼 보였다
                // (10/6 「젠레스가 안 떠요」). 자리표 하나만 남겨 왜 비었는지 한 줄로 밝힌다. 이번 기간 것이 먼저다.
                val notes = list.filter { it.note.isNotBlank() }
                val placeholder = notes.firstOrNull { it.current } ?: notes.firstOrNull() ?: return@mapNotNull null
                CombatModeClears(
                    game = key.first,
                    mode = key.second,
                    current = placeholder.takeIf { it.current },
                    previous = placeholder.takeIf { !it.current },
                )
            }
            .sortedWith(
                compareBy(
                    { gameOrder.indexOf(it.game).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE },
                    { it.current?.hasLineup != true && it.previous?.hasLineup != true },
                    { MODE_ORDER.indexOf(it.mode).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE },
                    { it.mode },
                ),
            )
    }

    /**
     * 층 표기 — **API 가 준 이름을 그대로 쓴다.**
     *
     * 한때 시즌명이 앞에 겹쳐 나오는 게 지저분해 떼어냈는데("학원괴담•12스타라이즈 모드" →
     * "12스타라이즈 모드"), 층마다 남는 꼬리가 달라 어떤 줄은 "11" 한 글자만 남았다.
     * 인게임 표기를 우리가 재구성하면 이런 식으로 어긋난다 — 원문을 건드리지 않는다.
     *
     * (원신 나선 비경은 이름이 없어 "12-3" 으로 만드는데, 그것도 HoYoLAB 자신이 `max_floor` 에
     *  쓰는 형식을 그대로 따른 것이다 — [HoyolabApi.abyssClear] 주석 참고.)
     *
     * 27.60.0 엔드콘텐츠 장부 왼쪽 칸(폭 56)에선 원문이 5줄로 늘어 아래 규칙만 정해 다시 뗀다
     * (그 뒤 방 이름은 편성 위 한 줄 타이틀로 옮겼고, 규칙은 그대로다).
     * 시즌명은 히어로 라벨에 이미 있다.
     * 1. 이름이 「{season}•」 로 시작할 때만 그 앞을 뗀다(다른 접두 「나이트•1」 은 그대로).
     * 2. 「스타라이즈 모드」 꼬리는 떼어 보조 줄 [roomSub] 로 내린다.
     * 3. 숫자만 남으면 「{n}층」 — 예전 「11」 한 글자 줄이 다시 생기지 않게.
     * 4. 떼고 나서 비면 원문.
     */
    fun roomLabel(name: String, season: String): String {
        val rest = afterSeason(name, season).substringBefore(HoyolabApi.STARRISE).trim()
        if (rest.isEmpty()) return name
        if (rest.all { it in '0'..'9' }) rest.toIntOrNull()?.let { return "${it}층" }
        return rest
    }

    /** 층 보조 줄 — 「스타라이즈 모드」 층이면 「스타라이즈」, 아니면 빈 문자열([roomLabel] 규칙 2). */
    fun roomSub(name: String, season: String): String {
        val rest = afterSeason(name, season)
        // 이름이 꼬리뿐이면 roomLabel 이 원문을 그리므로 보조 줄을 겹쳐 달지 않는다.
        return if (rest.contains(HoyolabApi.STARRISE) && rest.substringBefore(HoyolabApi.STARRISE).isNotBlank()) {
            HoyolabApi.STARRISE
        } else ""
    }

    /** 장부 타이틀 줄 보조 「스타라이즈 · 시각/점수」 — [roomSub] 와 [CombatRoom.detail] 을 잇는다. 없는 칸은 뺀다. */
    fun roomMeta(room: CombatRoom, season: String): String =
        listOf(roomSub(room.name, season), room.detail.trim()).filter { it.isNotEmpty() }.joinToString(" · ")

    private fun afterSeason(name: String, season: String): String =
        if (season.isNotEmpty()) name.removePrefix("$season•") else name

    /**
     * 카드 상단 요약 — 별 총합과 만점. 만점을 모르는 모드(허구 이야기 · 종말의 환영은 점수 기반)가
     * 한 층이라도 섞이면 [ClearSummary.maxStars] 는 0 이고, 화면은 분모 없이 "★ 12" 로 그린다.
     */
    fun summary(clear: CombatClear): ClearSummary {
        val rooms = clear.rooms.filterNot { it.isEmpty }
        val max = clear.maxTotal.takeIf { it > 0 }
            ?: if (rooms.isNotEmpty() && rooms.all { it.maxStars > 0 }) rooms.sumOf { it.maxStars } else 0
        return ClearSummary(stars = rooms.sumOf { it.stars }, maxStars = max, rooms = rooms.size)
    }

    /**
     * 화면에 그릴 층 순서 — **가장 높은 층이 맨 위**(맨 위 층을 펼쳐 둔다).
     *
     * API 마다 순서가 반대다(나선 비경은 9층부터, 혼돈의 기억은 12층부터 온다). 층 이름의 숫자를 비교해
     * 오름차순으로 왔으면 뒤집는다. 이름에서 숫자를 못 읽는 층이 있으면 API 순서를 그대로 둔다 —
     * 표기를 우리가 재구성하지 않는 것과 같은 이유다([roomLabel]).
     */
    fun displayRooms(clear: CombatClear): List<CombatRoom> {
        val rooms = clear.rooms.filterNot { it.isEmpty }
        if (rooms.size < 2) return rooms
        val keys = rooms.map { floorKey(it.name) }
        if (keys.any { it.isEmpty() }) return rooms
        return if (compareKeys(keys.first(), keys.last()) < 0) rooms.reversed() else rooms
    }

    /**
     * 모드별 줄 단위(27.60.0 엔드콘텐츠) — 「12개 간」 · 「N개 판 더 보기」.
     * 나선 비경은 12-3 같은 칸이라 「간」. 목록에 없는 모드(혼돈의 기억 · 허구 이야기 · 종말의 환영 …)는 「층」.
     */
    fun unit(mode: String): String = when (mode) {
        "나선 비경" -> "간"
        "화폐전쟁" -> "판"
        "현실 속 환상극" -> "막"
        "모의 세계 섬멸전" -> "보스"
        "이상 중재", "지맥 제압전", "임계 시뮬레이션" -> "도전"
        else -> "층"
    }

    /**
     * 히어로 큰 값 — 「값 한 모양」. 별 모드는 별 합계 + 만점(알 때만), 평가 · 점수 모드는 [CombatClear.scoreLabel] 을
     * 첫 「 · 」에서 값(V)과 부가(X)로 나눈다(「S+ · 120,234 / 150,000점」 → S+ / 120,234 / 150,000점).
     * 점수 모드인데 점수가 비면 빈 값 — 화면은 큰 값 자리 없이 라벨 · 보조만 그린다.
     */
    fun value(clear: CombatClear): ClearValue {
        if (clear.scoreLabel.isNotBlank()) {
            return ClearValue(clear.scoreLabel.substringBefore(" · "), extra = clear.scoreLabel.substringAfter(" · ", ""))
        }
        if (clear.mode in SCORE_MODES) return ClearValue("")
        val s = summary(clear)
        return ClearValue("${s.stars}", of = if (s.maxStars > 0) "/${s.maxStars}" else "", star = true)
    }

    /** 장부 줄 값 — 평가가 있으면 평가만(V), 아니면 별(만점을 알 때만 분모). 둘 다 없으면 빈 값. */
    fun roomValue(room: CombatRoom): ClearValue = when {
        room.rating.isNotBlank() -> ClearValue(room.rating)
        room.stars > 0 -> ClearValue("${room.stars}", of = if (room.maxStars > 0) "/${room.maxStars}" else "", star = true)
        else -> ClearValue("")
    }

    /**
     * 히어로 머리 「나선 비경 · 11월 상반」 — 이번 시즌이 아니면 「지난 시즌」을 끼운다(탭 없이 지난 시즌만 보일 때도 알 수 있게).
     * 화폐전쟁은 주간 기록이라 시즌명이 없으면 「이번 주」.
     */
    fun heroLabel(clear: CombatClear): String = listOfNotNull(
        clear.mode,
        "지난 시즌".takeIf { !clear.current },
        clear.season.ifBlank { "이번 주".takeIf { clear.mode == "화폐전쟁" } },
    ).joinToString(" · ")

    /** 히어로 보조 줄 「부가 · N개 {단위} · 마지막 기록 11/22 22:54」 — 없는 칸은 뺀다. */
    fun heroSub(clear: CombatClear): String = listOfNotNull(
        value(clear).extra.ifBlank { null },
        "${summary(clear).rooms}개 ${unit(clear.mode)}",
        clear.lastMillis.takeIf { it > 0 }?.let { "마지막 기록 ${DateUtil.shortDateTime(it)}" },
    ).joinToString(" · ")

    /** 히어로 주력 줄 머리 — 기간은 이 시즌 · 지난 시즌 · 이번 주(화폐전쟁), 젠레스는 「요원」. */
    fun rosterTitle(clear: CombatClear): String {
        val period = when {
            clear.mode == "화폐전쟁" -> "이번 주"
            !clear.current -> "지난 시즌"
            else -> "이 시즌"
        }
        return "$period 가장 많이 쓴 ${if (clear.game == Game.ZZZ.displayName) "요원" else "캐릭터"}"
    }

    /** 장부 「더 보기」 버튼 글자. */
    fun moreLabel(mode: String, remaining: Int): String = "${remaining}개 ${unit(mode)} 더 보기"

    /** 게임 필터 칩에 올릴 게임(표시명) — 카드 순서 그대로, 중복 없이. */
    fun games(modes: List<CombatModeClears>): List<String> = modes.map { it.game }.distinct()

    private fun floorKey(name: String): List<Int> =
        Regex("\\d+").findAll(name).mapNotNull { it.value.toIntOrNull() }.toList()

    private fun compareKeys(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until minOf(a.size, b.size)) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return a.size.compareTo(b.size)
    }
}

/** 모드 카드 상단 요약. [maxStars] 가 0 이면 만점을 모른다(점수 기반 모드). */
data class ClearSummary(val stars: Int, val maxStars: Int, val rooms: Int)

/**
 * 「값 한 모양」(27.60.0 엔드콘텐츠) — 히어로 큰 값과 장부 줄 값이 같은 칸으로 그린다.
 * [value] V(별 수 · 평가 · 등급), [of] D(「/36」 — 만점을 알 때만, 아니면 빈 문자열), [extra] X(점수 · 시간 같은 부가),
 * [star] 면 V 앞에 별 아이콘.
 */
data class ClearValue(val value: String, val of: String = "", val extra: String = "", val star: Boolean = false)
