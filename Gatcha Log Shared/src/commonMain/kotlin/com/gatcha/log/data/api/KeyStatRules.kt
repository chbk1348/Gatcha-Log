package com.gatcha.log.data.api

import com.gatcha.log.data.api.StatTok.*

/**
 * 캐릭터 스탯 상세에서 **캐릭별 주요 스탯**을 강조하기 위한 정규 스탯 토큰.
 * 게임마다 라벨 표기가 달라(원신 "공격력(%)", HSR "화염 피해", ZZZ "화염 속성 피해 보너스" 등)
 * 라벨을 이 토큰으로 정규화한 뒤 룰 집합과 대조한다.
 */
enum class StatTok {
    HP, HP_PCT, ATK, ATK_PCT, DEF, DEF_PCT,
    EM,                 // 원소 마스터리(GI)
    CRIT_RATE, CRIT_DMG,
    ER,                 // 원소 충전 효율(GI)
    HEAL,               // 치유(량) 보너스
    PHYS_DMG,           // 물리 피해 보너스
    ELEM_DMG,           // ○○ 원소/속성 피해(속성 무관 흡수)
    SPD, BREAK, EHR, RES,                    // HSR: 속도/격파 특수효과/효과 명중/효과 저항
    IMPACT, ANOM_MASTERY, ANOM_PROF, PEN, ENERGY,  // ZZZ: 충격력/이상 마스터리/이상 장악력/관통률/에너지
    OTHER,
}

/**
 * 캐릭터별 주요 스탯 룰. **순수 함수·오프라인**(commonMain, 단위테스트 가능).
 *  - HSR: 캐릭터 예외([HSR_EXCEPTIONS]) → 운명의 길(path).
 *  - ZZZ: 캐릭터 예외([ZZZ_EXCEPTIONS]) → 직업(specialty).
 *  - GI : 캐릭터 예외([GI_EXCEPTIONS]) → 기본(치명+공격%+원소피해). HoYoLAB 추천은 [resolveKeyStats] 에서 본다.
 * 스타레일 · 젠레스는 예외에도 없고 길 · 직업도 모르면 null(판정 불가) — 치명으로 넘겨짚지 않는다.
 */
object KeyStatRules {

    /**
     * 룰로 판정한 유효옵션. **판정 근거가 없으면 null** — 치명타로 넘겨짚지 않는다.
     *
     * 예전엔 운명의 길·직업을 못 읽으면 치명타 2종으로 떨어졌다. 강조 표시용일 땐 큰 문제가
     * 아니었지만, 이 집합이 유효 점수의 분자가 되면서 '치명타를 안 쓰는 캐릭터인데 치명타가
     * 유효옵션'인 결과가 그대로 점수로 드러났다. 모르면 모른다고 하고 사용자가 정하게 한다.
     */
    fun keyStatsOrNull(
        gameKey: String,
        @Suppress("UNUSED_PARAMETER") element: String = "",
        path: String = "",
        specialty: String = "",
        charId: Int = 0,
    ): Set<StatTok>? = when (gameKey) {
        // 캐릭터 예외 → 운명의 길. 같은 길이라도 계수가 다른 캐릭터(블레이드 HP · 반디 격파 · 카프카 지속 피해)가 있다.
        "hsr", "starrail" -> HSR_EXCEPTIONS[charId] ?: HSR_BY_PATH[path]
        // ⚠️ 직업을 못 읽으면 **판정 불가로 둔다(폴백 금지).** 치명타 2종으로 넘겨짚었다가,
        // 치명타를 안 쓰는 '이상' 캐릭터까지 치명타가 유효옵션으로 잡혀 점수가 거짓이 된 적이 있다.
        // 점수가 0 으로 보이는 게 불편해도, 틀린 점수를 자신 있게 보여주는 것보다 낫다.
        // 사용자는 '기준' 시트에서 직접 고를 수 있고, 화면에도 '유효옵션 판정 불가'로 밝힌다.
        "zzz" -> ZZZ_EXCEPTIONS[charId] ?: ZZZ_BY_SPECIALTY[specialty]
        else -> GI_EXCEPTIONS[charId] ?: GI_DEFAULT
    }

    /** 정규화된 주요-스탯 토큰 집합. 판정 불가면 빈 집합(강조 대상 없음). */
    fun keyStats(
        gameKey: String,
        element: String = "",
        path: String = "",
        specialty: String = "",
        charId: Int = 0,
    ): Set<StatTok> = keyStatsOrNull(gameKey, element, path, specialty, charId) ?: emptySet()

    /** UI 헬퍼 — 이 라벨이 강조 대상인가(정규화 실패=OTHER는 항상 false). */
    fun isKey(keySet: Set<StatTok>, label: String): Boolean =
        normStat(label).let { it != OTHER && it in keySet }

    /**
     * 게임별로 사용자가 고를 수 있는 유효옵션 후보 — **그 게임에 존재하는 전 항목.**
     *
     * 예전엔 '부옵션으로 붙는 스탯'만 추렸는데, 그러면 룰이 뽑은 유효옵션 중 목록에 없는 것
     * (원신 원소 피해 보너스·스타레일 속도/격파 특수효과·젠레스 이상 마스터리 등)이 **화면에 안 보이면서
     * 선택된 상태로 남는다** — 사용자가 볼 수도 해제할 수도 없었다. 주스탯 전용·고정값까지 전부 낸다.
     *
     * 순서 = 화면 표시 순서([orderedKeyStats])다. 자주 쓰는 것부터 → 게임 고유 → 고정값 순.
     */
    fun selectableStats(gameKey: String): List<StatTok> = when (gameKey) {
        "hsr", "starrail" -> listOf(
            CRIT_RATE, CRIT_DMG, ATK_PCT, HP_PCT, DEF_PCT,
            SPD, BREAK, EHR, RES, ENERGY, ELEM_DMG, HEAL,
            ATK, HP, DEF,
        )
        "zzz" -> listOf(
            CRIT_RATE, CRIT_DMG, ATK_PCT, HP_PCT, DEF_PCT,
            IMPACT, ANOM_MASTERY, ANOM_PROF, PEN, ENERGY, ELEM_DMG,
            ATK, HP, DEF,
        )
        else -> listOf(
            CRIT_RATE, CRIT_DMG, ATK_PCT, HP_PCT, DEF_PCT,
            EM, ER, ELEM_DMG, PHYS_DMG, HEAL,
            ATK, HP, DEF,
        )
    }

    private val HSR_BY_PATH: Map<String, Set<StatTok>> = mapOf(
        "파멸" to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG, BREAK, SPD),
        "수렵" to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG, SPD),
        "지식" to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG, SPD),
        "화합" to setOf(SPD, EHR, ATK_PCT, BREAK),
        "풍요" to setOf(HP_PCT, HEAL, SPD),
        "보존" to setOf(DEF_PCT, HP_PCT, SPD),
        "공허" to setOf(EHR, SPD, BREAK),
        "기억" to setOf(CRIT_RATE, CRIT_DMG, SPD, ATK_PCT),
        "환락" to setOf(CRIT_RATE, CRIT_DMG, SPD, ATK_PCT),
    )

    /**
     * 운명의 길 규칙이 틀리는 스타레일 캐릭터. 키=캐릭터 id(HoYoLAB · mihomo · Yatta 공통).
     * 계수(HP · 방어 · 격파 · 지속 피해 · 치명 피해 버프)가 길의 대표 역할과 다른 캐릭터만 둔다.
     */
    internal val HSR_EXCEPTIONS: Map<Int, Set<StatTok>> = mapOf(
        1205 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG, SPD), // 블레이드(파멸 · HP 계수)
        1404 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG, SPD), // 마이데이(파멸 · HP 계수)
        1310 to setOf(BREAK, ATK_PCT, SPD),                        // 반디(파멸 · 격파)
        1317 to setOf(BREAK, ATK_PCT, SPD),                        // 라파(지식 · 격파)
        1315 to setOf(BREAK, ATK_PCT, SPD),                        // 부트힐(수렵 · 격파, 치명은 격파에서 환산)
        1308 to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG, SPD), // 아케론(공허 · 치명 딜러)
        1005 to setOf(ATK_PCT, SPD, EHR, ELEM_DMG),                // 카프카(공허 · 지속 피해)
        1307 to setOf(ATK_PCT, SPD, EHR, ELEM_DMG),                // 블랙 스완(공허 · 지속 피해)
        1108 to setOf(ATK_PCT, SPD, EHR, ELEM_DMG),                // 삼포(공허 · 지속 피해)
        1210 to setOf(ATK_PCT, SPD, EHR, ELEM_DMG),                // 계네빈(공허 · 지속 피해)
        1111 to setOf(ATK_PCT, SPD, EHR, ELEM_DMG),                // 루카(공허 · 지속 피해)
        1410 to setOf(ATK_PCT, SPD, EHR, ELEM_DMG),                // 히실렌스(공허 · 감전 · 연소 · 열상 · 풍화, Yatta 스킬 설명)
        1101 to setOf(CRIT_DMG, SPD),                              // 브로냐(화합 · 치명 피해 버프)
        1306 to setOf(CRIT_DMG, SPD),                              // 스파클(화합 · 치명 피해 버프)
        1313 to setOf(CRIT_DMG, SPD),                              // 선데이(화합 · 치명 피해 버프)
        1403 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, SPD),           // 트리비(화합 · HP 계수 딜)
        1203 to setOf(ATK_PCT, HEAL, SPD),                         // 나찰(풍요 · 공격력 치유)
        1301 to setOf(BREAK, HEAL, SPD),                           // 갤러거(풍요 · 격파)
        1222 to setOf(ATK_PCT, BREAK, HEAL, SPD),                  // 영사(풍요 · 공격력 · 격파)
        1409 to setOf(HP_PCT, HEAL, SPD),                          // 히아킨(기억 · 힐러)
        1407 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG),      // 카스토리스(기억 · HP 계수)
        1304 to setOf(DEF_PCT, CRIT_RATE, CRIT_DMG, SPD),          // 어벤츄린(보존 · 방어 계수 딜)
        1208 to setOf(HP_PCT, SPD),                                // 부현(보존 · HP 계수, 방어 무관)
    )

    private val ZZZ_BY_SPECIALTY: Map<String, Set<StatTok>> = mapOf(
        "강공" to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG, PEN),
        "격파" to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, IMPACT),
        "이상" to setOf(ANOM_MASTERY, ANOM_PROF, ATK_PCT, ELEM_DMG),
        "지원" to setOf(ENERGY, ATK_PCT, CRIT_DMG, IMPACT),
        "방어" to setOf(DEF_PCT, HP_PCT, IMPACT),
        // 명파 5명(1051 · 1371 · 1441 · 1471 · 1531) 모두 Enka HighlightProps = HP · 치확 · 치피(+실효 능력).
        "명파" to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG),
    )

    /**
     * 직업 규칙이 틀리거나 직업을 못 읽는(7번 직업은 [zzzSpecialtyKo] 미매핑) 젠레스 에이전트.
     * 키=에이전트 id. 근거는 Enka store `zzz/avatars.json` 의 `HighlightProps`(에이전트별 주요 스탯).
     */
    internal val ZZZ_EXCEPTIONS: Map<Int, Set<StatTok>> = mapOf(
        1611 to setOf(DEF_PCT, CRIT_RATE, CRIT_DMG, PEN, ELEM_DMG), // Claret(7번 직업 · 방어 · 치명)
        1091 to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG), // 미야비(이상 · 치명 딜러)
        1211 to setOf(PEN, ATK_PCT, ENERGY),                   // 리나(지원 · 관통률 버프)
        // ⚠️ HighlightProps 31401 은 영문 Anomaly Mastery = 인게임 한국어 「이상 장악력」(Enka locs) = [ANOM_PROF].
        1411 to setOf(ATK_PCT, ANOM_PROF, ENERGY),             // 유즈하(지원 · 이상 장악력)
        1451 to setOf(HP_PCT, ENERGY),                         // Lucia(지원 · HP)
        1511 to setOf(ATK_PCT, ANOM_MASTERY, ANOM_PROF, IMPACT), // NangongYu(격파 · 이상)
        1271 to setOf(ATK_PCT, IMPACT),                        // 세스(방어 · 공격력)
        1421 to setOf(ATK_PCT, IMPACT),                        // PanYinhu(방어 · 공격력)
    )

    private val GI_DEFAULT = setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG)

    /**
     * 기본(치명+공격%+원소피해)이 아닌 원신 캐릭. 키=Enka avatarId(HoYoLAB 과 같다).
     * HoYoLAB 연동 계정은 응답의 추천 속성([EnkaChar.recommendedProps])이 먼저다 — 이 표는 Enka 쇼케이스 ·
     * 추천이 비어 온 캐릭터의 폴백이다. 계수(HP · 방어 · 원소 마스터리 · 치유 · 물리)가 기본과 다른 캐릭터만 둔다.
     */
    internal val GI_EXCEPTIONS: Map<Int, Set<StatTok>> = mapOf(
        10000030 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG),  // 종려(HP 스케일)
        10000070 to setOf(HP_PCT, ELEM_DMG, EM),                   // 니로우(HP·개화)
        10000089 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG),  // 푸리나(HP 스케일)
        10000046 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG, EM), // 후타오(HP 스케일)
        10000073 to setOf(EM, ELEM_DMG, CRIT_RATE, CRIT_DMG),      // 나히다(EM)
        10000014 to setOf(HP_PCT, HEAL, ER),                       // 바바라(힐러)
        10000054 to setOf(HP_PCT, HEAL, ELEM_DMG),                 // 코코미(힐러·HP)
        10000051 to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, PHYS_DMG), // 유라(물리)
        10000038 to setOf(DEF_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG), // 알베도(방어)
        10000034 to setOf(DEF_PCT, CRIT_RATE, CRIT_DMG, PHYS_DMG), // 노엘(방어·물리)
        10000055 to setOf(DEF_PCT),                                // 고로(방어 서포터)
        // HP 계수 딜러
        10000087 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG),      // 느비예트
        10000060 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG, ER),  // 야란
        10000102 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG, EM),  // 말라니(증발)
        10000079 to setOf(HP_PCT, ATK_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG), // 데히야(HP·공격 혼합)
        10000095 to setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG, HEAL, ER), // 시그윈(HP·치유)
        // HP 계수 서포터 · 힐러 · 실드
        10000072 to setOf(HP_PCT, ER),                  // 캔디스
        10000074 to setOf(HP_PCT, ER),                  // 레일라(실드)
        10000061 to setOf(HP_PCT, ER),                  // 키라라(실드)
        10000090 to setOf(HP_PCT, ER),                  // 슈브르즈
        10000050 to setOf(HP_PCT, ER),                  // 토마(실드)
        10000082 to setOf(HP_PCT, HEAL, ER),            // 백출
        10000077 to setOf(HP_PCT, HEAL, ER),            // 요요
        10000080 to setOf(HP_PCT, HEAL, ER),            // 미카
        10000068 to setOf(HP_PCT, HEAL, ER),            // 도리
        10000039 to setOf(HP_PCT, HEAL, ER),            // 디오나(실드·치유)
        10000032 to setOf(HP_PCT, HEAL, ER),            // 베넷(치유 HP · 버프는 기초 공격력)
        10000065 to setOf(EM, HP_PCT, HEAL),            // 쿠키 시노부(치유 HP · 격화/만개 EM)
        // 방어 계수
        10000057 to setOf(DEF_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG), // 아라타키 이토
        10000100 to setOf(DEF_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG), // 카치나
        10000094 to setOf(DEF_PCT, ATK_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG), // 치오리(공격·방어 혼합)
        10000064 to setOf(DEF_PCT, ER),                 // 운근
        10000103 to setOf(DEF_PCT, ER),                 // 실로닌
        // 원소 마스터리 서포터
        10000047 to setOf(EM, ER),                      // 카에데하라 카즈하
        10000043 to setOf(EM, ER),                      // 설탕
        10000081 to setOf(EM, ER),                      // 카베(만개)
        10000107 to setOf(EM, ER),                      // 시틀라리
        // 물리
        10000020 to setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, PHYS_DMG), // 레이저
        // 공격력 계수 힐러 · 버퍼(치명 무관)
        10000035 to setOf(ATK_PCT, HEAL),               // 치치
        10000088 to setOf(ATK_PCT, HEAL, ER),           // 샤를로트
        10000063 to setOf(ATK_PCT, ER),                 // 신학
        10000093 to setOf(ATK_PCT, HEAL, ER),           // 한운
    )

    /**
     * 원신 HoYoLAB property_type → 토큰. 숫자는 게임 FightProp 번호(2 HP · 3 HP% · 6 공격% … 40~46 원소 피해).
     * 이름(property_map)은 HP 와 HP% 가 둘 다 "HP" 로 와서 이름으로는 못 가른다.
     */
    internal fun giPropTok(type: Int): StatTok = when (type) {
        2 -> HP; 3 -> HP_PCT; 5 -> ATK; 6 -> ATK_PCT; 8 -> DEF; 9 -> DEF_PCT
        20 -> CRIT_RATE; 22 -> CRIT_DMG; 23 -> ER; 26 -> HEAL; 28 -> EM; 30 -> PHYS_DMG
        in 40..46 -> ELEM_DMG
        else -> OTHER
    }
}

/**
 * EnkaStatLine.label(핵심 스탯 셀·유물 메인/서브) → 정규 토큰. 매칭 실패 시 [StatTok.OTHER].
 * 구체 규칙을 일반 규칙보다 먼저 검사한다. commonTest 접근 위해 internal.
 */
internal fun normStat(raw: String): StatTok {
    val s = raw.trim()
    // 1) 치명 — 피해 일반 분기보다 먼저.
    //    ZZZ 는 응답이 계정 언어라 zzzKrStat 매핑을 못 타고 영문("CRIT Rate"/"CRIT DMG")이 그대로 올 수 있다.
    //    바깥 조건에 CRIT 을 요구하므로 "Ice DMG Bonus" 같은 속성 피해는 여기 걸리지 않는다.
    if (s.contains("치명") || s.contains("CRIT", ignoreCase = true)) {
        if (s.contains("확률") || s.contains("Rate", ignoreCase = true)) return CRIT_RATE
        if (s.contains("피해") || s.contains("DMG", ignoreCase = true)) return CRIT_DMG
    }
    // 2) 피해 보너스 — 물리 vs 원소/속성
    //    ⚠️ 영문("Ice DMG Bonus")도 함께 본다. 치명(CRIT DMG)은 위에서 이미 걸러졌다.
    if (s.contains("피해") || s.contains("DMG", ignoreCase = true)) {
        return if (s.contains("물리") || s.contains("Physical", ignoreCase = true)) PHYS_DMG else ELEM_DMG
    }
    // 3) 치유
    if (s.contains("치유")) return HEAL
    // 4) 파생/특수 스탯(구체어 우선)
    //    ⚠️ 젠레스 응답은 **계정 언어를 따라간다.** 여태 치명만 영문을 봤고 나머지는 전부
    //    OTHER 로 떨어져, 영문 계정에서는 디스크 점수가 통째로 0 이었다(2026-09-08 제보).
    //    ⚠️ 영문과 한국어의 이름이 **엇갈린다**(Enka zzz locs): Anomaly Mastery = 「이상 장악력」,
    //    Anomaly Proficiency = 「이상 마스터리」. 예전엔 영문을 글자 그대로 옮겨 둘이 뒤바뀌었다(11/30 수정).
    //    '이상 숙련'은 그 시절 앱이 "Anomaly Mastery" 를 옮긴 이름이라 캐시 호환용으로 장악력으로 읽는다.
    if (s.contains("장악") || s.contains("숙련") || s.contains("Anomaly Mastery", ignoreCase = true)) return ANOM_PROF
    if (s.contains("Proficiency", ignoreCase = true)) return ANOM_MASTERY
    // ⚠️ '이상 마스터리'(ZZZ)를 '원소 마스터리'(GI)보다 **먼저** 본다.
    // 순서를 뒤집으면 ZZZ 의 이상 마스터리가 EM 으로 잡혀, 젠레스 유효옵션 후보에 없는 토큰이 되어
    // 강조·유효 점수에서 통째로 빠진다.
    if (s.contains("이상") && s.contains("마스터리")) return ANOM_MASTERY
    if (s.contains("마스터리")) return EM
    if (s.contains("격파")) return BREAK
    // 인게임 표기는 "효과 명중". "적중"은 옛 표기라 남은 데이터 호환용으로 같이 받는다.
    if (s.contains("명중") || s.contains("적중")) return EHR
    if (s.contains("효과 저항") || s.contains("효과저항")) return RES
    if (s.contains("속도")) return SPD
    if (s.contains("충격") || s.contains("Impact", ignoreCase = true)) return IMPACT
    if (s.contains("관통") || s.contains("PEN", ignoreCase = true)) return PEN
    if (s.contains("충전")) return ER                 // 원소 충전 효율(GI)
    if (s.contains("에너지") || s.contains("Energy", ignoreCase = true)) return ENERGY  // 에너지 자동 회복(ZZZ)
    // 5) 기본 3스탯 — (%) 여부로 분기
    val pct = s.contains("%") || s.contains("(%)")
    if (s.contains("HP") || s.startsWith("생명")) return if (pct) HP_PCT else HP
    if (s.contains("공격") || s.contains("ATK", ignoreCase = true)) return if (pct) ATK_PCT else ATK
    if (s.contains("방어") || s.contains("DEF", ignoreCase = true)) return if (pct) DEF_PCT else DEF
    return OTHER
}

/**
 * 스탯 토큰의 표시명 — **인게임 옵션명 그대로.**
 *
 * 같은 개념이라도 게임마다 부르는 이름이 다르다(HSR '치유량 보너스' vs GI '치유 보너스',
 * ZZZ '에너지 자동 회복' vs HSR '에너지 회복 효율'). 앱이 임의로 줄여 부르면 인게임 화면과
 * 대조가 안 되므로 [gameKey] 로 갈라 실제 표기를 쓴다.
 *
 * 퍼센트 계열은 인게임에선 같은 이름이 두 번(고정값/비율) 나오지만, 칩에서는 구분이 안 되므로
 * `%` 를 붙여 표기한다.
 */
/**
 * 고정 메인 슬롯 — **사용자가 바꿀 수 없는 자리.**
 *
 * 원신 생명의 꽃(HP 고정)·죽음의 깃털(공격력 고정), 스타레일 머리(HP)·핸드(공격력)가 그렇다.
 * 여기에 적합 표식을 붙이면 "잘 골랐다"는 칭찬도 "잘못 골랐다"는 지적도 뜻이 없다.
 */
private val FIXED_MAIN_SLOTS = setOf(
    "생명의 꽃", "생의 꽃", "죽음의 깃털",   // 원신
    "머리", "핸드", "손",                    // 스타레일
)

/**
 * 이 유물의 **메인 옵션이 캐릭터에 맞는가**.
 *
 * 점수는 서브 옵션만 본다(굴림 운). 그런데 실제 성능은 메인이 가른다 — 성배가 치확인지
 * 방어력인지, 모래가 공격%인지 HP 인지. 그 사실이 점수 어디에도 안 잡혀서 **엉뚱한 메인을
 * 낀 유물도 부옵션만 좋으면 만점**이었다(PRD P3).
 *
 * 점수에 섞지 않고 **표식만** 낸다. 섞으면 "굴림 운"이라는 지표의 뜻이 흐려진다.
 *
 * ⚠️ **맞을 때만 true 다. 틀렸다고 말하지 않는다.**
 * 유효옵션 집합은 서브 옵션 기준이라 메인의 정답을 다 담고 있지 않다 — 스타레일 연결 매듭의
 * 에너지 재생 효율, 원신 모래의 원소 충전 효율은 실전에서 정답인데 집합에는 없다.
 * "맞다"는 근거는 있어도 "틀렸다"는 근거는 없으므로, 없는 쪽은 침묵한다.
 */
fun isMainFit(
    gameKey: String,
    slot: String,
    mainLabel: String,
    mainValue: String,
    keySet: Set<StatTok>,
): Boolean {
    if (!usesArtifactScore(gameKey)) return false      // 점수를 안 쓰면 기준도 없다
    if (keySet.isEmpty()) return false                 // 유효옵션 판정 불가
    if (slot.trim() in FIXED_MAIN_SLOTS) return false  // 고를 수 없는 자리
    // ⚠️ **값의 % 를 라벨에 얹어 판정한다.** 응답의 메인 라벨은 "공격력"인데 값이 "46.6%" 인
    // 식이라(비율형), 라벨만 넘기면 [normStat] 이 고정 공격력으로 읽어 유효옵션과 어긋난다.
    val label = if (mainValue.contains("%") && !mainLabel.contains("%")) "$mainLabel%" else mainLabel
    val tok = normStat(label)
    return tok != StatTok.OTHER && tok in keySet
}

fun statLabel(t: StatTok, gameKey: String = ""): String {
    val gi = gameKey == "genshin"
    val hsr = gameKey == "hsr" || gameKey == "starrail"
    val zzz = gameKey == "zzz"
    return when (t) {
        HP -> "HP"; HP_PCT -> "HP%"
        ATK -> "공격력"; ATK_PCT -> "공격력%"
        DEF -> "방어력"; DEF_PCT -> "방어력%"
        EM -> "원소 마스터리"
        CRIT_RATE -> "치명타 확률"; CRIT_DMG -> "치명타 피해"
        ER -> "원소 충전 효율"
        HEAL -> if (hsr) "치유량 보너스" else "치유 보너스"
        PHYS_DMG -> "물리 피해 보너스"
        ELEM_DMG -> if (gi) "원소 피해 보너스" else "속성 피해 보너스"
        SPD -> "속도"; BREAK -> "격파 특수효과"; EHR -> "효과 명중"; RES -> "효과 저항"
        IMPACT -> "충격력"; ANOM_MASTERY -> "이상 마스터리"; ANOM_PROF -> "이상 장악력"
        PEN -> "관통률"
        ENERGY -> if (zzz) "에너지 자동 회복" else "에너지 회복 효율"
        OTHER -> "기타"
    }
}

/**
 * 유효옵션 판정 결과와 **그 출처**.
 *
 * 점수가 왜 그렇게 나왔는지 화면에서 밝히기 위해 출처를 함께 들고 다닌다 —
 * 사용자가 직접 고른 것인지, 앱이 추정한 것인지, 아예 모르는 것인지.
 */
data class KeyStatVerdict(val stats: Set<StatTok>, val source: KeyStatSource)

enum class KeyStatSource {
    /** 사용자가 직접 고름 — 언제나 최우선. */
    USER,

    /** 앱이 정함 — 캐릭터 예외 표 · 원신 HoYoLAB 추천 · 기본값 · 운명의 길 · 직업. */
    RULE,

    /** 판정 근거 없음 — 점수를 내지 않는다. */
    NONE,
}

/** 유효옵션 저장 키 — "genshin:10000030" 처럼 게임+캐릭터로 고유. */
fun keyStatOverrideKey(gameKey: String, charId: Int): String = "$gameKey:$charId"

/**
 * 유효옵션을 **표시 순서가 고정된 목록**으로.
 *
 * [KeyStatVerdict.stats] 는 Set 이다. Kotlin 에서는 `setOf(...)` 가 LinkedHashSet 이라 선언 순서가
 * 유지되지만, **iOS 로 넘어가면 Swift `Set` 이 되면서 그 순서가 사라진다** — 캐릭터 상세에 들어갈
 * 때마다 유효옵션 칩이 뒤죽박죽으로 나왔다. 순서를 여기서 못 박아 양 플랫폼이 같게 보이도록 한다.
 *
 * 기준은 [KeyStatRules.selectableStats] 순서다. 편집 모드의 후보 칩과 **같은 배열**이라
 * '바꾸기'를 눌러도 칩이 제자리에 있다. 후보에 없는 토큰(원소 피해·속도 등 부옵션이 아닌 것)은
 * 뒤에 enum 선언 순으로 붙인다.
 */
fun orderedKeyStats(gameKey: String, stats: Set<StatTok>): List<StatTok> {
    if (stats.isEmpty()) return emptyList()
    val preferred = KeyStatRules.selectableStats(gameKey)
    return preferred.filter { it in stats } +
        stats.filter { it !in preferred }.sortedBy { it.ordinal }
}

/**
 * 유효옵션을 정한다. 순서: 사용자 설정 > 원신 예외 표 > 원신 HoYoLAB 추천([EnkaChar.recommendedProps])
 * > 룰(원신 기본값 · 스타레일 예외 → 운명의 길 · 젠레스 예외 → 직업).
 * [overrides] 는 [keyStatOverrideKey] → 토큰 이름 집합(저장 형식이 문자열이라 여기서 파싱).
 */
fun resolveKeyStats(
    gameKey: String,
    char: EnkaChar,
    overrides: Map<String, Set<String>>,
): KeyStatVerdict {
    overrides[keyStatOverrideKey(gameKey, char.id)]?.let { names ->
        val stats = names.mapNotNull { n -> StatTok.entries.firstOrNull { it.name == n } }.toSet()
        if (stats.isNotEmpty()) return KeyStatVerdict(stats, KeyStatSource.USER)
    }
    // 원신 HoYoLAB 추천 속성 — 예외 표에 없는 캐릭터만(표에 있으면 표가 먼저, 사용자 결정 11/30).
    // 표를 고치지 않아도 새 캐릭터가 기본값(치명)으로 떨어지지 않는다.
    if (gameKey == "genshin" && char.id !in KeyStatRules.GI_EXCEPTIONS) {
        val rec = char.recommendedProps.map(KeyStatRules::giPropTok).filter { it != StatTok.OTHER }.toSet()
        if (rec.isNotEmpty()) return KeyStatVerdict(rec, KeyStatSource.RULE)
    }
    val rule = KeyStatRules.keyStatsOrNull(gameKey, char.element, char.path, char.specialty, char.id)
    return if (rule == null) KeyStatVerdict(emptySet(), KeyStatSource.NONE)
    else KeyStatVerdict(rule, KeyStatSource.RULE)
}
