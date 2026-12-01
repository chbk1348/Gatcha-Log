package com.gatcha.log.data

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 상세 개편(27.60.0) — 지난 행사 타임라인 파싱 · 히어로 상태 줄 · 다음 무대까지 분 · 예매 바 · 입장 특전 파싱.
 * 지난 행사 값은 `config/hoyoland/past.json`, 웰컴 키트는 `config/hoyoland/editions/2026.json`.
 */
class HoyolandDetailTest {

    @Test
    fun 지난_행사_2026() {
        val s = HoyolandPastEvent(
            "호요랜드 2026",
            listOf(
                HoyolandFact("기간", "2026.10.2 ~ 10.5 (4일)"),
                HoyolandFact("장소", "일산 킨텍스 제2전시장 7·8홀 · 후면광장"),
                HoyolandFact("티켓", "30,000원(수수료 포함) · 매진 · 조별 입장(A~F)"),
                HoyolandFact("관람객", "약 3만 4천 명 (4일)"),
                HoyolandFact("참여 IP", "원신 · 붕괴3rd · 스타레일 · 젠레스 · 미해결사건부"),
                HoyolandFact("구성", "체험존 · 굿즈 · 푸드 · 창작전시/DIY · 무대"),
            ),
        ).summary()
        assertEquals("2026", s.year)
        assertEquals("", s.tag)
        assertEquals("10.2 ~ 10.5 · 4일", s.period)
        assertEquals("약 3만 4천 명", s.visitors)
        assertEquals("30,000원", s.ticket)
        assertEquals(listOf("원신", "붕괴3rd", "스타레일", "젠레스", "미해결사건부"), s.ips)
    }

    @Test
    fun 지난_행사_2025() {
        val s = HoyolandPastEvent(
            "호요랜드 2025",
            listOf(
                HoyolandFact("기간", "2025.10.9 ~ 10.12 (4일)"),
                HoyolandFact("관람객", "약 3만 2천 명 (4일)"),
                HoyolandFact("티켓", "29,000원(예매수수료 별도) · 전 회차 매진 · 게임별 웰컴키트"),
            ),
        ).summary()
        assertEquals("10.9 ~ 10.12 · 4일", s.period)
        assertEquals("약 3만 2천 명", s.visitors)
        assertEquals("29,000원", s.ticket)
        assertEquals("", s.venue, "없는 사실은 빈 값")
        assertEquals(emptyList(), s.ips)
    }

    @Test
    fun 지난_행사_2024_첫_개최() {
        val s = HoyolandPastEvent(
            "호요랜드 2024 (첫 개최)",
            listOf(
                HoyolandFact("기간", "2024.10.31 ~ 11.3 (4일)"),
                HoyolandFact("관람객", "5만 명 이상 (4일)"),
                HoyolandFact("티켓", "13,000원 · 회차당 1인 1매"),
            ),
        ).summary()
        assertEquals("2024", s.year)
        assertEquals("첫 개최", s.tag)
        assertEquals("10.31 ~ 11.3 · 4일", s.period)
        assertEquals("5만 명 이상", s.visitors)
        assertEquals("13,000원", s.ticket)
    }

    private val e = HoyolandDefaults.event.copy(
        edition = "호요랜드 2026",
        startYmd = "2026-10-02",
        endYmd = "2026-10-05",
        days = listOf(
            HoyolandDay(
                "2026-10-03",
                listOf(
                    HoyolandSlot("14:00", "A", game = "원신", minutes = 40),
                    HoyolandSlot("17:10", "B", game = "원신", minutes = 40),
                    HoyolandSlot("18:00", "C", game = "원신", minutes = 40),
                ),
            ),
        ),
    )

    private fun at(d: Int, h: Int, m: Int, month: Int = 10): Long =
        LocalDateTime(2026, month, d, h, m).toInstant(TimeZone.of("Asia/Seoul")).toEpochMilliseconds()

    @Test
    fun 히어로_상태_줄() {
        assertEquals("호요랜드 2026", e.detailTitle)
        assertEquals("10.2(금) 개막 · 4일간", e.heroStatusDetail(at(1, 12, 0)))
        assertEquals(0, e.heroDaysFilled(at(1, 12, 0)))
        assertEquals("2일차 · 10.3(토)", e.heroStatusDetail(at(3, 12, 0)))
        assertEquals(2, e.heroDaysFilled(at(3, 12, 0)))
        assertEquals("10.2(금) ~ 10.5(월)", e.heroStatusDetail(at(6, 12, 0)))
        assertEquals(4, e.heroDaysFilled(at(6, 12, 0)))
    }

    @Test
    fun 날_막대는_6일까지만() {
        assertEquals(4, e.heroDayCells(at(1, 12, 0)))
        assertEquals(6, e.copy(endYmd = "2026-10-07").heroDayCells(at(1, 12, 0)))
        assertEquals(0, e.copy(endYmd = "2026-10-08").heroDayCells(at(1, 12, 0)), "7일이면 숨김")
        assertEquals(0, e.copy(startYmd = "", endYmd = "").heroDayCells(at(1, 12, 0)), "일정 미정은 숨김")
    }

    @Test
    fun 무대_사이_다음_무대까지_분과_그다음_편() {
        val t = at(3, 16, 30)
        assertNull(e.liveStageSlot(t))
        assertEquals(40, e.minutesUntilNextStage(t))
        assertEquals("18:00", e.stageSlotAfterNext(t)?.slot?.time)
        assertEquals(-1, e.minutesUntilNextStage(at(3, 19, 0)), "오늘 무대가 끝나면 -1")
    }

    @Test
    fun 히어로_상태_줄_오늘_개막_내일_개막_일정_미정() {
        assertEquals("1일차 · 10.2(금)", e.heroStatusDetail(at(2, 9, 0)))
        assertEquals("10.2(금) 개막 · 4일간", e.heroStatusDetail(at(1, 23, 59)), "내일 개막")
        assertEquals("10.2(금) 개막 · 4일간", e.heroStatusDetail(at(20, 12, 0, month = 9)), "개막 전")
        assertEquals("", e.copy(startYmd = "", endYmd = "").heroStatusDetail(at(2, 9, 0)), "일정 미정")
    }

    @Test
    fun 제목_대체값() {
        assertEquals("호요랜드 2027", e.copy(startYmd = "", edition = "호요랜드 2027").detailTitle)
        assertEquals("호요랜드", e.copy(startYmd = "", edition = "호요랜드").detailTitle)
    }

    @Test
    fun 그날_내_입장() {
        val g = e.copy(entryGroups = listOf(HoyolandEntryGroup("A", "10:00"), HoyolandEntryGroup("B")))
        val entry = HoyolandEntry(mapOf("2026-10-02" to "A", "2026-10-03" to "B"))
        assertEquals("A조 10:00", g.entryGroupTime(entry, "2026-10-02"))
        assertEquals("B조", g.entryGroupTime(entry, "2026-10-03"), "시각을 모르면 조까지")
        assertEquals("", g.entryGroupTime(entry, "2026-10-04"), "안 가는 날")
        assertEquals("", e.entryGroupTime(entry, "2026-10-02"), "조 편성이 없으면")
    }

    @Test
    fun 예매_오픈까지_일수() {
        val t = e.copy(ticket = HoyolandTicket(HoyolandTicketStatus.ANNOUNCED, openYmd = "2026-09-14", openHour = 19))
        assertEquals(3, t.daysUntilTicketOpen(at(11, 12, 0, month = 9)))
        assertEquals(0, t.daysUntilTicketOpen(at(14, 9, 0, month = 9)), "오늘")
        assertEquals(0, t.daysUntilTicketOpen(at(20, 9, 0, month = 9)), "지남")
        assertEquals(0, e.copy(ticket = HoyolandTicket(HoyolandTicketStatus.UNDECIDED)).daysUntilTicketOpen(at(1, 9, 0)), "빈 값")
    }

    @Test
    fun 예매_바_상태별_문구() {
        val open = HoyolandTicket(HoyolandTicketStatus.ANNOUNCED, vendor = "티켓링크", openLabel = "9월 14일(월) 19:00", openYmd = "2026-09-14", openHour = 19, url = "https://t")
        val a = e.copy(ticket = open)
        assertEquals("9.14(월) 19:00", a.ticketOpenShortLabel())
        assertEquals(HoyolandTicketBar("예매 · 3일 뒤", "9.14(월) 19:00 오픈", false), a.ticketBar(at(11, 12, 0, month = 9)))
        // 오픈 시각이 지났는데 어드민이 상태를 안 바꿨다 — 판매 중으로 본다.
        assertEquals(HoyolandTicketBar("예매 · 판매 중", "티켓링크", true), a.ticketBar(at(14, 19, 0, month = 9)))
        assertEquals(
            HoyolandTicketBar("예매 · 판매 중", "예매처 준비 중", false),
            e.copy(ticket = HoyolandTicket(HoyolandTicketStatus.ON_SALE)).ticketBar(at(20, 9, 0, month = 9)),
            "예매처 · 주소가 없으면",
        )
        assertEquals(
            HoyolandTicketBar("예매 · 판매 중", "예매하기", true),
            e.copy(ticket = HoyolandTicket(HoyolandTicketStatus.ON_SALE, url = "https://t")).ticketBar(at(20, 9, 0, month = 9)),
            "예매처 이름만 없으면",
        )
        assertEquals(HoyolandTicketBar("예매", "일정 미정", false), e.copy(ticket = HoyolandTicket(HoyolandTicketStatus.UNDECIDED)).ticketBar(at(1, 9, 0)))
        assertEquals(HoyolandTicketBar("예매", "매진", false), e.copy(ticket = open.copy(status = HoyolandTicketStatus.SOLD_OUT)).ticketBar(at(20, 9, 0, month = 9)))
    }

    /** 목록 순서가 시각 순이 아니고 「종일」 칸이 섞인 날. */
    private val mixed = e.copy(
        days = listOf(
            HoyolandDay(
                "2026-10-03",
                listOf(
                    HoyolandSlot("종일", "체험존"),
                    HoyolandSlot("18:00", "B", minutes = 40),
                    HoyolandSlot("09:00", "A", minutes = 40),
                ),
            ),
        ),
    )

    @Test
    fun 다음_무대는_시각_순_못_읽는_칸은_건너뜀() {
        val t = at(3, 8, 30)
        assertEquals("09:00", mixed.nextStageSlot(t)?.slot?.time)
        assertEquals("18:00", mixed.stageSlotAfterNext(t)?.slot?.time)
        assertEquals(30, mixed.minutesUntilNextStage(t), "「종일」에 걸려 -1 로 떨어지지 않는다")
    }

    @Test
    fun 다음_무대_표기_60분_경계와_자정() {
        val midnight = mixed.nextStageWait(at(3, 0, 5))!!
        assertEquals("2일차 · 10.3(토)", mixed.heroStatusDetail(at(3, 0, 5)))
        assertEquals(listOf("09:00", "다음 무대", "다음 무대 · 09:00"), listOf(midnight.number, midnight.unit, midnight.kicker))
        assertEquals("09:00", mixed.nextStageWait(at(3, 8, 0))?.number, "60분이면 시각")
        val near = mixed.nextStageWait(at(3, 8, 1))!!
        assertEquals(listOf("59", "분 뒤 다음 무대", "다음 무대 · 59분 뒤"), listOf(near.number, near.unit, near.kicker))
        assertNull(mixed.nextStageWait(at(3, 19, 0)), "오늘 무대가 끝나면 없다")
    }

    @Test
    fun 웰컴_키트_2026_파싱() {
        val common = HoyolandProgram(
            "웰컴 키트 — 공통",
            "고른 게임과 무관하게 전원 받습니다.\n· 행사 부클릿\n· 호요랜드2026 부직포백\n· 입장 팔찌\n\n게임별 특전은 예매 때 고른 게임 것만 받을 수 있고 현장 교환은 안 됩니다. 다른 게임 특전은 굿즈존에서 따로 사야 합니다(게임별 1인 5개).",
        ).perkDetail()!!
        assertEquals(listOf("고른 게임과 무관하게 전원 받습니다."), common.lead)
        assertEquals(listOf("행사 부클릿", "호요랜드2026 부직포백", "입장 팔찌"), common.items)
        assertEquals(1, common.notes.size)
        assertTrue(common.rewards.isEmpty())

        val genshin = HoyolandProgram(
            "웰컴 키트 — 원신",
            "· 미니피규어 디오라마 세트(콜롬비나)\n· 리딤코드\n   · 원석 100\n   · 모라 20,000\n   · 영웅의 경험 5\n   · 정제용 마법 광물 5",
            deadline = "리딤코드 계정당 4회 · 모험등급 5 이상",
        ).perkDetail()!!
        assertEquals("원신", genshin.name)
        assertEquals(listOf("미니피규어 디오라마 세트(콜롬비나)"), genshin.items)
        assertEquals(listOf("원석 100", "모라 20,000", "영웅의 경험 5", "정제용 마법 광물 5"), genshin.rewards)
        assertEquals("계정당 4회 · 모험등급 5 이상", genshin.deadline)

        val hsr = HoyolandProgram(
            "웰컴 키트 — 붕괴: 스타레일",
            "· 호요랜드2026 비치타올\n· 붕괴: 스타레일 홀로그램 티켓\n· 리딤코드\n   · 성옥 100\n   · 신용포인트 20,000\n   · 여행 가이드 5\n   · 정제한 에테르 5",
            deadline = "리딤코드 10.1 23:59 ~ 12.31 23:59 · 계정당 4회",
        ).perkDetail()!!
        assertEquals("붕괴: 스타레일", hsr.name)
        assertEquals(listOf("호요랜드2026 비치타올", "붕괴: 스타레일 홀로그램 티켓"), hsr.items)
        assertEquals("10.1 23:59 ~ 12.31 23:59 · 계정당 4회", hsr.deadline)

        val zzz = HoyolandProgram(
            "웰컴 키트 — 젠레스 존 제로",
            "· 이아스 블록\n· 홀로그램 티켓\n· 리딤코드\n   · 폴리크롬 100\n   · 데니 20,000\n   · 선임 조사원 기록 3",
            deadline = "리딤코드 10.1 00:00 ~ 2027.1.1 00:00 · UID당 4회",
        ).perkDetail()!!
        assertEquals(listOf("폴리크롬 100", "데니 20,000", "선임 조사원 기록 3"), zzz.rewards)

        assertNull(HoyolandProgram("웰컴 키트 — 원신", "현장에서 받아요").perkDetail(), "구성품이 없으면 옛 목록")
        assertNull(HoyolandProgram("웰컴 키트 — 원신", "· 키링\n   · 원석 100").perkDetail(), "리딤코드 밖 들여쓴 줄")
    }

    @Test
    fun 웰컴_키트_2024_2025_파싱() {
        // 2024 — 제목에 게임이 없는 한 건. 머리말 · 구성품만, 「리딤코드 (…)」 는 구성품이다.
        val y2024 = HoyolandProgram(
            "웰컴 키트",
            "입장 팔찌 하나에 한 세트씩 받았어요.\n· 홀로그램 티켓 (게임별 1매 · 총 4매)\n· 리딤코드 (게임별 1매 · 총 4매)\n· 호요랜드 부직포백\n· 부스별 이벤트 가이드북\n· 삼성 갤럭시 스토어 쿠폰",
        ).perkDetail()!!
        assertEquals("", y2024.name)
        assertEquals(listOf("입장 팔찌 하나에 한 세트씩 받았어요."), y2024.lead)
        assertEquals(5, y2024.items.size)
        assertEquals("리딤코드 (게임별 1매 · 총 4매)", y2024.items[1])

        val common2025 = HoyolandProgram(
            "웰컴 키트 — 공통",
            "예매할 때 고른 게임 것을 받았어요.\n· 고른 게임의 한정 굿즈 1종\n· 그 게임의 리딤코드 · 홀로그램 티켓\n· 행사 리플릿 · 이벤트 가이드북\n· 갤럭시 스토어 쿠폰\n· 부직포백\n· 입장 팔찌\n\n다른 게임의 키트 굿즈는 굿즈존에서 게임별 1인 5개까지 살 수 있었어요(리딤코드 · 홀로그램 티켓 없이 본품만).",
        ).perkDetail()!!
        assertEquals(listOf("예매할 때 고른 게임 것을 받았어요."), common2025.lead)
        assertEquals(6, common2025.items.size)
        assertEquals(1, common2025.notes.size)

        // 2025 원신 — 보상 없는 「리딤코드」로 끝난다. 그 줄이 조용히 빠지지 않게 옛 목록으로.
        assertNull(HoyolandProgram("웰컴 키트 — 원신", "· 원신 미니니 2026 캘린더(리월)\n· 리딤코드").perkDetail())

        val hsr2025 = HoyolandProgram(
            "웰컴 키트 — 붕괴: 스타레일",
            "· 앰포리어스 테마 특전 티셔츠\n· 리딤코드\n   · 성옥 100\n   · 신용포인트 20,000\n   · 여행 가이드 5\n   · 정제한 에테르 5",
            deadline = "리딤코드 10.8 00:00 ~ 12.31 23:59 · 계정당 4회",
        ).perkDetail()!!
        assertEquals(listOf("앰포리어스 테마 특전 티셔츠"), hsr2025.items)
        assertEquals(4, hsr2025.rewards.size)
        assertEquals("10.8 00:00 ~ 12.31 23:59 · 계정당 4회", hsr2025.deadline)

        val zzz2025 = HoyolandProgram(
            "웰컴 키트 — 젠레스 존 제로",
            "· 이아스 누들 스토퍼\n· 리딤코드\n   · 폴리크롬 100\n   · 데니 20,000\n   · 선임 조사원 기록 3",
            deadline = "리딤코드 10.9 01:00 ~ 12.31 01:00 · UID당 4회",
        ).perkDetail()!!
        assertEquals(listOf("폴리크롬 100", "데니 20,000", "선임 조사원 기록 3"), zzz2025.rewards)
    }

    @Test
    fun 리딤코드_다음_들여쓰지_않은_줄이면_옛_목록() {
        assertNull(HoyolandProgram("웰컴 키트 — 원신", "· 키링\n· 리딤코드\n· 포스터").perkDetail())
    }

    @Test
    fun 판매_중_전환은_표기_시각_분까지() {
        val half = e.copy(ticket = HoyolandTicket(HoyolandTicketStatus.ANNOUNCED, openLabel = "9월 14일(월) 19:30", openYmd = "2026-09-14", openHour = 19, url = "https://t"))
        assertEquals(false, half.isTicketOnSaleNow(at(14, 19, 15, month = 9)), "openHour 19 정각이 아니라 19:30")
        assertEquals(true, half.isTicketOnSaleNow(at(14, 19, 30, month = 9)))
        val noHour = e.copy(ticket = HoyolandTicket(HoyolandTicketStatus.ANNOUNCED, openLabel = "2026.09.14(월) 19:00", openYmd = "2026-09-14", openHour = 0))
        assertEquals(false, noHour.isTicketOnSaleNow(at(14, 10, 0, month = 9)), "openHour 0 이어도 표기 19:00 을 따른다")
        assertEquals(true, noHour.isTicketOnSaleNow(at(14, 19, 0, month = 9)))
    }

    @Test
    fun 이후_무대는_시작_시각이_다른_첫_편() {
        val same = e.copy(
            days = listOf(
                HoyolandDay(
                    "2026-10-03",
                    listOf(
                        HoyolandSlot("14:00", "메인", minutes = 40),
                        HoyolandSlot("14:00", "서브", minutes = 40),
                        HoyolandSlot("18:00", "C", minutes = 40),
                    ),
                ),
            ),
        )
        assertEquals("18:00", same.stageSlotAfterNext(at(3, 12, 0))?.slot?.time)
    }
}
