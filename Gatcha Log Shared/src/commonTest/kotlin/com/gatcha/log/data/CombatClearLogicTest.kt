package com.gatcha.log.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 클리어 편성의 이름 채우기 — [CombatClearLogic.withNames].
 *
 * 이 버그는 화면만 봐서는 못 잡는다. 아이콘은 HoYoLAB 이 준 그대로라 **맞고**, 이름만
 * 다른 게임 것으로 바뀌기 때문이다(스타레일 「달리아」 자리에 젠레스 「이블린」). 캐릭터를
 * 잘 아는 사람이 눈으로 보고 나서야 알아챘다 — 그래서 여기 못 박는다.
 */
class CombatClearLogicTest {

    private fun avatar(id: Int, name: String = "") = CombatAvatar(id = id, name = name, iconUrl = "icon$id")

    private fun clear(game: Game, vararg ids: Int) = CombatClear(
        game = game.displayName,
        mode = "혼돈의 기억",
        rooms = listOf(CombatRoom(name = "1층", firstHalf = ids.map { avatar(it) })),
    )

    @Test
    fun `층 이름은 시즌명 접두와 스타라이즈 꼬리만 떼고 숫자만 남으면 층을 붙인다`() {
        val l = CombatClearLogic
        assertEquals("난이도 04", l.roomLabel("항법과 어둠•난이도 04스타라이즈 모드", "항법과 어둠"))
        assertEquals("스타라이즈", l.roomSub("항법과 어둠•난이도 04스타라이즈 모드", "항법과 어둠"))
        assertEquals("난이도 03", l.roomLabel("항법과 어둠•난이도 03", "항법과 어둠"))
        assertEquals("", l.roomSub("항법과 어둠•난이도 03", "항법과 어둠"))
        assertEquals("12층", l.roomLabel("학원괴담•12", "학원괴담"))
        assertEquals("12층", l.roomLabel("학원괴담•12스타라이즈 모드", "학원괴담"))
        assertEquals("스타라이즈", l.roomSub("학원괴담•12스타라이즈 모드", "학원괴담"))
        assertEquals("4층", l.roomLabel("학원괴담•04", "학원괴담"))
        // 시즌명이 아닌 접두 · 원신 칸 · 시즌명 모름은 원문 그대로.
        assertEquals("나이트•1", l.roomLabel("나이트•1", "항법과 어둠"))
        assertEquals("12-3", l.roomLabel("12-3", ""))
        assertEquals("학원괴담•12", l.roomLabel("학원괴담•12", ""))
        assertEquals("", l.roomSub("학원괴담•12", ""))
        // 떼고 나서 비면 원문, 보조 줄은 겹쳐 달지 않는다.
        assertEquals("학원괴담•스타라이즈 모드", l.roomLabel("학원괴담•스타라이즈 모드", "학원괴담"))
        assertEquals("", l.roomSub("학원괴담•스타라이즈 모드", "학원괴담"))
    }

    @Test
    fun `장부 보조는 스타라이즈와 시각을 잇고 없는 칸은 뺀다`() {
        val l = CombatClearLogic
        val s = "항법과 어둠"
        assertEquals("스타라이즈 · 120초", l.roomMeta(CombatRoom(name = "$s•난이도 04스타라이즈 모드", detail = "120초"), s))
        assertEquals("스타라이즈", l.roomMeta(CombatRoom(name = "$s•난이도 04스타라이즈 모드"), s))
        assertEquals("120초", l.roomMeta(CombatRoom(name = "$s•난이도 03", detail = "120초"), s))
        assertEquals("", l.roomMeta(CombatRoom(name = "$s•난이도 03", detail = " "), s))
    }

    @Test
    fun `게임이 달라도 id 가 같으면 서로의 이름을 쓰지 않는다`() {
        // 실제 사고: 스타레일 달리아와 젠레스 이블린이 같은 id 를 쓴다.
        // 세 게임을 한 맵에 합쳐 넘기던 시절엔 뒤에 온 젠레스가 스타레일을 덮었다.
        val names = mapOf(
            Game.HSR.key to mapOf(1409 to "달리아"),
            Game.ZZZ.key to mapOf(1409 to "이블린"),
        )
        val out = CombatClearLogic.withNames(listOf(clear(Game.HSR, 1409)), names)
        assertEquals("달리아", out.single().rooms.single().firstHalf.single().name)
    }

    @Test
    fun `모르는 게임이면 이름을 채우지 않는다`() {
        // 다른 게임 맵으로 대신 채우느니 아이콘만 두는 편이 낫다.
        val names = mapOf(Game.ZZZ.key to mapOf(1409 to "이블린"))
        val out = CombatClearLogic.withNames(listOf(clear(Game.HSR, 1409)), names)
        assertEquals("", out.single().rooms.single().firstHalf.single().name)
    }

    @Test
    fun `이미 이름이 있으면 덮지 않는다`() {
        val withName = CombatClear(
            game = Game.HSR.displayName, mode = "혼돈의 기억",
            rooms = listOf(CombatRoom(name = "1층", firstHalf = listOf(avatar(1409, "원래이름")))),
        )
        val names = mapOf(Game.HSR.key to mapOf(1409 to "달리아"))
        val out = CombatClearLogic.withNames(listOf(withName), names)
        assertEquals("원래이름", out.single().rooms.single().firstHalf.single().name)
    }

    @Test
    fun `맵에 없는 캐릭터는 그대로 둔다`() {
        val names = mapOf(Game.HSR.key to mapOf(1001 to "마치 7일"))
        val out = CombatClearLogic.withNames(listOf(clear(Game.HSR, 9999)), names)
        val a = out.single().rooms.single().firstHalf.single()
        assertEquals("", a.name)
        assertEquals("icon9999", a.iconUrl, "이름을 못 찾아도 아이콘은 살아 있어야 한다")
    }

    @Test
    fun `후반 편성도 함께 채운다`() {
        val two = CombatClear(
            game = Game.HSR.displayName, mode = "혼돈의 기억",
            rooms = listOf(CombatRoom(
                name = "1층",
                firstHalf = listOf(avatar(1409)),
                secondHalf = listOf(avatar(1001)),
            )),
        )
        val names = mapOf(Game.HSR.key to mapOf(1409 to "달리아", 1001 to "마치 7일"))
        val room = CombatClearLogic.withNames(listOf(two), names).single().rooms.single()
        assertEquals("달리아", room.firstHalf.single().name)
        assertEquals("마치 7일", room.secondHalf.single().name)
    }

    @Test
    fun `맵이 비면 원본을 그대로 돌려준다`() {
        val input = listOf(clear(Game.HSR, 1409))
        assertTrue(CombatClearLogic.withNames(input, emptyMap()) === input)
    }

    private fun room(name: String, stars: Int = 3, max: Int = 3) =
        CombatRoom(name = name, stars = stars, maxStars = max, firstHalf = listOf(CombatAvatar(1)))

    @Test
    fun `층은 높은 층이 맨 위 — 오름차순으로 오면 뒤집는다`() {
        val abyss = CombatClear("원신", "나선 비경", rooms = listOf(room("11-3"), room("12-1"), room("12-3")))
        assertEquals(listOf("12-3", "12-1", "11-3"), CombatClearLogic.displayRooms(abyss).map { it.name })
        val moc = CombatClear("붕괴: 스타레일", "혼돈의 기억", rooms = listOf(room("12층"), room("11층")))
        assertEquals(listOf("12층", "11층"), CombatClearLogic.displayRooms(moc).map { it.name })
    }

    @Test
    fun `숫자를 못 읽는 층이 있으면 API 순서 그대로`() {
        val c = CombatClear("붕괴: 스타레일", "허구 이야기", rooms = listOf(room("시작"), room("2층")))
        assertEquals(listOf("시작", "2층"), CombatClearLogic.displayRooms(c).map { it.name })
    }

    @Test
    fun `요약 — 만점을 모르는 층이 섞이면 분모 없음`() {
        val full = CombatClear("원신", "나선 비경", rooms = listOf(room("12-1", 3), room("12-2", 2)))
        assertEquals(ClearSummary(5, 6, 2), CombatClearLogic.summary(full))
        val score = CombatClear("붕괴: 스타레일", "허구 이야기", rooms = listOf(room("4층", 3, 0), room("3층", 2, 0)))
        assertEquals(ClearSummary(5, 0, 2), CombatClearLogic.summary(score))
    }

    @Test
    fun `혼돈의 기억 — 시즌 만점을 알면 그 값을 쓴다(일반 9 + 스타라이즈 1)`() {
        val moc = CombatClear(
            "붕괴: 스타레일", "혼돈의 기억",
            rooms = listOf(room("12층", 3, 3), room("12스타라이즈 모드", 1, 1)),
            maxTotal = 10,
        )
        assertEquals(ClearSummary(4, 10, 2), CombatClearLogic.summary(moc))
    }

    // ── 편성이 없는 모드(자리표) ──

    private fun lineup(mode: String, current: Boolean) = CombatClear(
        "젠레스 존 제로", mode, current = current,
        rooms = listOf(CombatRoom(name = "4층", firstHalf = listOf(avatar(1)))),
    )
    private fun noRecord(mode: String, current: Boolean, note: String) =
        CombatClear("젠레스 존 제로", mode, current = current, note = note)

    @Test
    fun `편성이 한 건도 없는 모드는 사라지지 않고 이번 기간 안내 한 줄로 남는다`() {
        val clears = listOf(
            noRecord("시유 방어전", current = false, note = "3층 통과"),
            noRecord("시유 방어전", current = true, note = "4층 통과"),
        )
        val mode = CombatClearLogic.byMode(CombatClearLogic.grouped(clears)).single()
        assertEquals("4층 통과", mode.emptyNote)
        assertEquals(null, mode.previous)   // 빈 시즌 둘을 오가는 탭은 만들지 않는다
        assertEquals(listOf("젠레스 존 제로"), CombatClearLogic.games(listOf(mode)))
    }

    @Test
    fun `편성이 한 시즌이라도 있으면 빈 시즌 자리표는 버린다`() {
        val clears = listOf(noRecord("시유 방어전", current = true, note = "이번 기간에는 도전하지 않았어요"), lineup("시유 방어전", current = false))
        val mode = CombatClearLogic.byMode(clears).single()
        assertEquals("", mode.emptyNote)
        assertEquals(null, mode.current)        // 이번 시즌 미도전 → 화면은 지난 시즌을 바로 보인다
        assertEquals(true, mode.hasPrevious)
    }

    @Test
    fun `사유도 편성도 없는 기록은 버린다`() {
        assertEquals(emptyList(), CombatClearLogic.byMode(listOf(CombatClear("젠레스 존 제로", "시유 방어전"))))
        assertEquals(emptyList(), CombatClearLogic.grouped(listOf(CombatClear("젠레스 존 제로", "시유 방어전"))))
    }

    // ── 27.60.0 엔드콘텐츠 「값 한 모양」 · 단위 ─────────────────────────────

    @Test
    fun `평가 모드는 첫 가운뎃점에서 값과 부가로 나뉜다`() {
        val shiyu = lineup("시유 방어전", current = true).copy(scoreLabel = "S+ · 120,234 / 150,000점")
        assertEquals(ClearValue("S+", extra = "120,234 / 150,000점"), CombatClearLogic.value(shiyu))
        // 부가가 없으면 값만.
        assertEquals(ClearValue("28,000점"), CombatClearLogic.value(shiyu.copy(scoreLabel = "28,000점")))
        assertEquals("120,234 / 150,000점 · 1개 층", CombatClearLogic.heroSub(shiyu))
    }

    @Test
    fun `별 모드는 별 합계와 만점, 단위 수, 마지막 기록을 보인다`() {
        val abyss = CombatClear(
            "원신", "나선 비경", season = "11월 상반", lastMillis = 0L,
            rooms = listOf(
                CombatRoom("12-3", stars = 3, maxStars = 3, firstHalf = listOf(avatar(1))),
                CombatRoom("12-2", stars = 2, maxStars = 3, firstHalf = listOf(avatar(2))),
            ),
        )
        assertEquals(ClearValue("5", of = "/6", star = true), CombatClearLogic.value(abyss))
        assertEquals("2개 간", CombatClearLogic.heroSub(abyss))   // 시각을 모르면 「마지막 기록」은 뺀다
        assertTrue(CombatClearLogic.heroSub(abyss.copy(lastMillis = 1_700_000_000_000L)).startsWith("2개 간 · 마지막 기록 "))
        assertEquals("나선 비경 · 11월 상반", CombatClearLogic.heroLabel(abyss))
        assertEquals("나선 비경 · 지난 시즌 · 11월 상반", CombatClearLogic.heroLabel(abyss.copy(current = false)))
        // 방 값 — 별(만점 알 때만 분모) · 평가는 값만.
        assertEquals(ClearValue("3", of = "/3", star = true), CombatClearLogic.roomValue(abyss.rooms.first()))
        assertEquals(ClearValue("A"), CombatClearLogic.roomValue(CombatRoom("11/27 21:40", rating = "A")))
        assertEquals("8개 간 더 보기", CombatClearLogic.moreLabel("나선 비경", 8))
    }

    @Test
    fun `단위는 모드마다, 모르는 모드는 층`() {
        assertEquals("판", CombatClearLogic.unit("화폐전쟁"))
        assertEquals("보스", CombatClearLogic.unit("모의 세계 섬멸전"))
        assertEquals("도전", CombatClearLogic.unit("지맥 제압전"))
        assertEquals("층", CombatClearLogic.unit("혼돈의 기억"))
        assertEquals("층", CombatClearLogic.unit("시유 방어전"))
    }

    @Test
    fun `주력 머리는 기간을 따라가고 젠레스는 요원`() {
        val l = CombatClearLogic
        assertEquals("이 시즌 가장 많이 쓴 요원", l.rosterTitle(lineup("시유 방어전", current = true)))
        assertEquals("지난 시즌 가장 많이 쓴 요원", l.rosterTitle(lineup("시유 방어전", current = false)))
        assertEquals("이 시즌 가장 많이 쓴 캐릭터", l.rosterTitle(CombatClear("원신", "나선 비경")))
        val grid = CombatClear("붕괴: 스타레일", "화폐전쟁")
        assertEquals("이번 주 가장 많이 쓴 캐릭터", l.rosterTitle(grid))
        assertEquals("화폐전쟁 · 이번 주", l.heroLabel(grid))
        // 점수 모드인데 점수가 비면 「★0」 대신 빈 값.
        assertEquals(ClearValue(""), l.value(grid))
        assertEquals(ClearValue(""), l.value(lineup("시유 방어전", current = true)))
    }

    @Test
    fun `모드는 게임 안에서 기록 있는 것 먼저, 그 안은 고정 순서, 모르는 모드는 맨 뒤 가나다`() {
        val clears = listOf(
            noRecord("시유 방어전", current = true, note = "이번 기간에는 도전하지 않았어요"),
            lineup("하 모드", current = true),
            lineup("가 모드", current = true),
            lineup("모의 세계 섬멸전", current = false),   // 지난 시즌만 있어도 기록 있음
            lineup("임계 시뮬레이션", current = true),
        )
        assertEquals(
            listOf("임계 시뮬레이션", "모의 세계 섬멸전", "가 모드", "하 모드", "시유 방어전"),
            CombatClearLogic.byMode(clears).map { it.mode },
        )
    }
}
