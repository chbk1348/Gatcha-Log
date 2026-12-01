package com.gatcha.log.data.api

/**
 * 캐릭터 표시 문구 — **게임이 쓰는 말을 그대로 쓴다.**
 *
 * 세 게임을 한 화면에 담다 보니 원신 어휘로 통일하기 쉬운데, 그러면 그 게임 유저에게는
 * 낯선 말이 된다. 젠레스는 등급을 별로 세지 않고 **S급/A급 에이전트**로 부른다.
 */

/** 등급 표기. 별을 쓰지 않는 게임은 문자열로 돌려준다([usesStars] 로 구분). */
fun rarityLabel(gameKey: String, rarity: Int): String = when (gameKey) {
    "zzz" -> when (rarity) {
        5 -> "S급 에이전트"
        4 -> "A급 에이전트"
        3 -> "B급 에이전트"
        else -> ""
    }
    else -> "★".repeat(rarity.coerceIn(1, 5))
}

/**
 * 짧은 등급 표기 — 필터 칩·목록처럼 자리가 좁은 곳.
 * [rarityLabel] 은 "S급 에이전트"라 칩에 넣기엔 길다.
 */
fun rarityShort(gameKey: String, rarity: Int): String = when (gameKey) {
    "zzz" -> when (rarity) {
        5 -> "S급"
        4 -> "A급"
        3 -> "B급"
        else -> ""
    }
    else -> "${rarity}성"
}

/** 이 게임이 등급을 **별로** 표기하는가. 젠레스만 false. */
fun usesStars(gameKey: String): Boolean = gameKey != "zzz"

/**
 * 이 게임에서 **유물 점수를 쓰는가.**
 *
 * 젠레스는 폐지했다(2026-09-08 지시). 유효 롤 산식이 서는 전제가 약하다 —
 * 직업(`avatar_profession`)을 못 읽으면 유효옵션 판정이 통째로 불가라 점수가 0 이 되고,
 * 폴백으로 치명타를 넘겨짚으면 '이상' 캐릭터에서 거짓 점수가 된다([KeyStatRules] 참고).
 * 틀릴 수 있는 숫자를 화면 중심(링·순위)에 세우느니 **아예 재지 않는다.**
 *
 * false 면 점수·등급·링 게이지·로스터 순위를 **전부 그리지 않는다.**
 */
fun usesArtifactScore(gameKey: String): Boolean = gameKey != "zzz"

/**
 * 특별 배지 — 그 게임에서 **각별한 캐릭터**에게만 붙인다. 없으면 null.
 *
 * - 원신: **일곱신**(집정관)과 **콜롬비나**. 등급(★)만으로는 구분되지 않는 서사적 위치가 있다.
 * - 젠레스: **공허 사냥꾼** 진영. 응답의 `camp`([EnkaChar.camp])로 판정한다.
 *
 * ⚠️ 원신은 이름으로 판정한다. id 가 더 안전하지만 신규 집정관의 id 를 미리 알 수 없고,
 * 이름은 응답이 한국어로 주는 값이라 안정적이다. 새 집정관이 나오면 [GI_ARCHONS] 에 추가한다.
 */
fun specialBadge(gameKey: String, char: EnkaChar): String? = when (gameKey) {
    "genshin" -> GI_REGION_GODS[char.name]?.let { "${it}의 신" }
    "zzz" -> if (char.name in ZZZ_VOID_HUNTERS) "공허 사냥꾼" else null
    else -> null
}

/**
 * 원신에서 **한 지역을 대표하는 신** → 그 지역명. 배지에 "몬드의 신" 처럼 지역을 밝힌다.
 * 그냥 "일곱신" 이라고만 하면 누가 어디의 신인지가 안 남는다.
 *
 * 일곱신(집정관)에 **콜롬비나(노드크라이)** 를 함께 둔다 — 엄밀히는 집정관이 아니지만
 * 그 지역을 대표하는 위치라 배지의 취지는 같다.
 *
 * 새 집정관이 나오면 여기 추가한다.
 */
private val GI_REGION_GODS: Map<String, String> = mapOf(
    "벤티" to "몬드",           // 바르바토스 · 바람
    "종려" to "리월",           // 모락스 · 바위
    "라이덴 쇼군" to "이나즈마",  // 바알 · 번개
    "나히다" to "수메르",        // 부에르 · 풀
    "푸리나" to "폰타인",        // 포칼로스 · 물
    "마비카" to "나타",          // 불
    "츠릉" to "스네즈나야",      // 얼음
    "콜롬비나" to "노드크라이",   // 집정관은 아니지만 그 지역을 대표한다
)

/**
 * 젠레스 **공허 사냥꾼**.
 *
 * ⚠️ 진영(`camp`)으로는 못 가른다. 응답에 "공허 사냥꾼" 이라는 진영은 없고(2026-09-08 실측),
 * 이건 뉴에리두 최고 명예 **칭호**다 — 미야비가 속한 '대공동 특별행동부 제6과'는 그가
 * 과장으로 있는 조직일 뿐이라 야나기·소우카쿠·하루마사는 해당되지 않는다.
 *
 * 새 공허 사냥꾼이 나오면 여기 추가한다.
 */
private val ZZZ_VOID_HUNTERS = setOf(
    "미야비",    // 호시미 미야비 — 칭호 '일심무아', 최초 플레이어블 공허 사냥꾼
    "엽빛나",    // 현세대 공허 사냥꾼
    "레미엘",    // 진영은 '다야트 결사단'
)

/**
 * 캐릭터 **만렙**. 목록의 레벨 막대가 분모로 쓴다.
 *
 * ⚠️ **게임마다 다르다.** 원신 90 · 스타레일 80 · 젠레스 60 — 셋을 같은 값으로 두면
 * 스타레일 만렙 캐릭터가 목록에서 영영 "미완성"으로 보인다(80/90).
 *
 * 돌파 단계별 상한(20/40/50/60/70/80/90)까지는 반영하지 않는다 — 그러면 "만렙인데 돌파를 안 한
 * 상태" 를 또 구분해야 해서 막대 하나가 감당할 정보를 넘는다. 최종 상한만 본다.
 */
fun maxLevelOf(gameKey: String): Int = when (gameKey) {
    "hsr", "starrail" -> 80   // 균형 레벨 6 기준
    "zzz" -> 60               // 인터넷 등급 60 기준
    else -> 90                // 원신 — 모험 등급 55 기준
}

/** 돌파 단계 수 — 원신 운명의 자리 · 스타레일 성혼 · 젠레스 형상 시네마가 모두 여섯이다. */
const val RANK_STEPS = 6

/** 보유 캐릭터 줄의 돌파 눈금 켜진 칸 수(숫자도 이 값) — 비공개(rank -1)는 0, 넘치면 [RANK_STEPS]. */
fun rankTicks(rank: Int): Int = rank.coerceIn(0, RANK_STEPS)

/** 풀돌파(운명의 자리 · 성혼 · 형상 시네마 6) — 눈금 금색 · 「풀돌」 뱃지 · 초상 금테의 판정은 이것 하나(12/1). 비공개(-1)는 아니다. */
fun isFullRank(rank: Int): Boolean = rankTicks(rank) >= RANK_STEPS

/** 풀돌파 뱃지 글자 — 특별 · 소속 뱃지 다음에 붙는다. */
const val FULL_RANK_BADGE = "풀돌"

/** 목록 초상 빛 연출 대상 — 풀돌파 중 5성 · S급만(4성 · A급 풀돌파는 테 · 뱃지 · 눈금만). */
fun hasFullRankShine(rarity: Int, rank: Int): Boolean = rarity >= 5 && isFullRank(rank)

/** 보유 캐릭터 줄 둘째 줄 「물 · 5성」(젠레스 「얼음 · S급」) — 속성이 비었거나 모르는 등급이면 그 칸만 뺀다. */
fun rosterMeta(gameKey: String, char: EnkaChar): String =
    listOf(char.element, rarityShort(gameKey, char.rarity)).filter { it.isNotBlank() }.joinToString(" · ")

/** 보유 캐릭터 목록의 등급 섹션 하나 — 머리는 `rarityShort(game, rarity)` · 「N명」. */
data class RosterGroup(val rarity: Int, val chars: List<EnkaChar>)

/**
 * 보유 캐릭터 목록을 등급 섹션으로 묶는다(시안 F, 11/30) — 등급 내림차순(5 → 4 → 3), 같은 등급 안은 받은 순서 그대로.
 * 빈 등급은 섹션이 없다. 필터 · 검색을 거친 목록에 건다(한 등급만 남으면 섹션 하나).
 * 같은 id 가 두 번 오면 첫 번째만 남긴다 — 목록 키(id)가 겹치면 Android LazyColumn 이 멈춘다.
 */
fun rosterGroups(chars: List<EnkaChar>): List<RosterGroup> =
    chars.distinctBy { it.id }.groupBy { it.rarity }.entries.sortedByDescending { it.key }.map { RosterGroup(it.key, it.value) }

/** 보유 캐릭터 정렬(필터 시트 B, 11/30) — 등급순(기본, 등급 섹션) · 돌파순 · 기본순(응답 순서). 시트의 칩 순서도 이 순서다. */
enum class RosterSort { RARITY, RANK, ORIGINAL }

/** 정렬 칩 이름 — 돌파순은 게임이 부르는 이름에 「순」(운명의 자리순 · 성혼순 · 형상 시네마순). */
fun rosterSortLabel(gameKey: String, sort: RosterSort): String = when (sort) {
    RosterSort.RARITY -> "등급순"
    RosterSort.RANK -> rankTitle(gameKey) + "순"
    RosterSort.ORIGINAL -> "기본순"
}

/** 저장된 정렬 이름 → 정렬. 없거나 모르는 값은 등급순(예전 동작). */
fun rosterSortOf(name: String?): RosterSort = RosterSort.entries.firstOrNull { it.name == name } ?: RosterSort.RARITY

/**
 * 보유 캐릭터 필터 — 등급(0=전체) · 속성("" =전체) · 운명의 길("" =전체) · 이름(공백 무시, 대소문자 무시).
 * 같은 id 는 첫 번째만 — 필터 시트 「N명 보기」의 N 이 목록에 보이는 줄 수와 같아야 한다.
 */
fun rosterFilter(chars: List<EnkaChar>, rarity: Int, element: String, path: String, query: String): List<EnkaChar> {
    val q = query.trim()
    return chars.filter {
        (rarity == 0 || it.rarity == rarity) &&
            (element.isBlank() || it.element == element) &&
            (path.isBlank() || it.path == path) &&
            (q.isBlank() || it.name.contains(q, ignoreCase = true))
    }.distinctBy { it.id }
}

/**
 * 정렬에 맞춘 목록 묶음. 등급순은 [rosterGroups](등급 섹션), 그 밖은 **머리 없는 묶음 하나**(rarity 0 — 화면은 머리 · 띠를 그리지 않는다).
 * 돌파순: 돌파 내림차순(비공개 -1 은 0 뒤 맨 끝) → 등급 내림차순 → 레벨 내림차순 → 응답 순서. 기본순: 응답 순서 그대로.
 * 같은 id 는 첫 번째만 남긴다(목록 키 겹침 방지). 빈 목록이면 묶음이 없다.
 */
fun rosterSections(chars: List<EnkaChar>, sort: RosterSort): List<RosterGroup> {
    if (sort == RosterSort.RARITY) return rosterGroups(chars)
    val unique = chars.distinctBy { it.id }
    if (unique.isEmpty()) return emptyList()
    // sortedWith 는 안정 정렬이라 마지막 동점은 응답 순서로 남는다.
    val ordered = if (sort == RosterSort.RANK) {
        unique.sortedWith(compareByDescending<EnkaChar> { it.rank }.thenByDescending { it.rarity }.thenByDescending { it.level })
    } else unique
    return listOf(RosterGroup(0, ordered))
}

/** 정련 눈금 칸 수 — 원신 R1~R5 · 스타레일 중첩 1~5 · 젠레스 1~5 로 모두 다섯이다. */
const val REFINE_TICKS = 5

/** 캐릭터 목록의 게임 줄 이름 — 짧은 이름. */
fun enkaGameLabel(gameKey: String): String = when (gameKey) {
    "genshin" -> "원신"
    "hsr", "starrail" -> "스타레일"
    "zzz" -> "젠레스"
    else -> gameKey
}

/** 돌파 단계를 그 게임이 부르는 이름 — 「돌파 정보」 섹션과 단계 이름의 폴백에 쓴다. */
fun rankTitle(gameKey: String): String = when (gameKey) {
    "genshin" -> "운명의 자리"
    "zzz" -> "형상 시네마"
    else -> "성혼"
}

/** 캐릭터가 드는 장비의 이름. 픽업 줄의 [com.gatcha.log.data.weaponLabelOf] 와 같은 말이다. */
fun weaponTerm(gameKey: String): String = when (gameKey) {
    "genshin" -> "무기"
    "zzz" -> "W-엔진"
    else -> "광추"
}

/** 부위별로 끼우는 유물의 이름. */
fun relicTerm(gameKey: String): String = when (gameKey) {
    "genshin" -> "성유물"
    "zzz" -> "드라이브 디스크"
    else -> "유물"
}

// ═══ 캐릭터 상세 B안(히어로 + 탭, 11/30) ═══

/** 캐릭터 상세 탭 — 칸 순서도 이 순서. 기본은 장비이고, 고른 탭은 앱 실행 중에만 기억한다(저장 안 함). */
enum class CharTab { STATS, EQUIP, RANK }

/** 탭 이름 — 셋째 칸은 게임이 부르는 돌파 이름(운명의 자리 · 성혼 · 형상 시네마). */
fun charTabLabel(gameKey: String, tab: CharTab): String = when (tab) {
    CharTab.STATS -> "스탯"
    CharTab.EQUIP -> "장비"
    CharTab.RANK -> rankTitle(gameKey)
}

/**
 * 히어로 메타 줄 — 「물 · 5성 · Lv.90」, 스타레일 「화염 · 5성 · 파멸 · Lv.80」, 젠레스 「서리 · S급 · 이상 · Lv.60」.
 * 운명의 길 · 직업은 등급 뒤. 빈 칸은 뺀다.
 */
fun heroMeta(gameKey: String, char: EnkaChar): String =
    listOf(char.element, rarityShort(gameKey, char.rarity), char.path.ifBlank { char.specialty }, "Lv.${char.level}")
        .filter { it.isNotBlank() }.joinToString(" · ")

/** 히어로 뱃지 하나 — [specialBadge] 우선, 없으면 소속(젠레스는 응답의 camp, 원신 · 스타레일은 도감에서 온 [camp]). 없으면 null. */
fun heroBadge(gameKey: String, char: EnkaChar, camp: String?): String? =
    specialBadge(gameKey, char) ?: char.camp.ifBlank { camp.orEmpty() }.ifBlank { null }

/** 히어로 돌파 줄 「운명의 자리 2 / 6」 — 비공개(rank -1)는 0. */
fun rankLine(gameKey: String, rank: Int): String = "${rankTitle(gameKey)} ${rankTicks(rank)} / $RANK_STEPS"

/** 돌파 탭 머리 오른쪽 「2 / 6 개방」. */
fun rankOpenLabel(rank: Int): String = "${rankTicks(rank)} / $RANK_STEPS 개방"

/** 정련 표기 — 원신 「재련 5」 · 스타레일 「중첩 5」 · 젠레스 「R5」. */
fun refineLabel(gameKey: String, refinement: Int): String = when (gameKey) {
    "genshin" -> "재련 $refinement"
    "zzz" -> "R$refinement"
    else -> "중첩 $refinement"
}

/** 무기 메타 「Lv.90 · 재련 5」 — 정련 단계가 없으면(0) 레벨만. */
fun weaponMeta(gameKey: String, weapon: EnkaWeapon): String =
    if (weapon.refinement > 0) "Lv.${weapon.level} · ${refineLabel(gameKey, weapon.refinement)}" else "Lv.${weapon.level}"

/** 세트 요약 — 「황금 극단 4세트」, 둘이면 「A 2세트 · B 2세트」. 없으면 빈 문자열(화면은 비운다). */
fun setSummary(sets: List<EnkaSet>): String = sets.joinToString(" · ") { "${it.name} ${it.count}세트" }

/** 세트 효과 줄의 뱃지 — 스타레일 차원계 장신구 세트에만 「장신구」(11/30). 유물 세트 · 다른 게임은 null. */
fun setKindBadge(set: EnkaSet): String? = set.kind.takeIf { it == "장신구" }

/** 무기 없음 안내. */
fun noWeaponText(gameKey: String): String = when (gameKey) {
    "genshin" -> "무기를 장착하지 않았어요"
    "zzz" -> "W-엔진을 장착하지 않았어요"
    else -> "광추를 장착하지 않았어요"
}

/** 유물 0장 안내 — 히어로 점수 라벨과 장비 탭이 같은 말을 쓴다. */
fun noRelicText(gameKey: String): String = when (gameKey) {
    "genshin" -> "장착한 성유물이 없어요"
    "zzz" -> "장착한 드라이브 디스크가 없어요"
    else -> "장착한 유물이 없어요"
}
