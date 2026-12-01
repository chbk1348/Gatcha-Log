package com.gatcha.log.data.api

/**
 * 장비 탭 성유물 · 유물 · 디스크의 **세트별 묶음** 하나(12/1) — 세트 머리 · 효과 줄 · 그 세트 유물 줄.
 * [count] 는 묶음에 든 유물 수(「N개 장착」). [effects] 는 2세트 → 4세트 순. 세트가 없는 1개짜리는 「2세트 미발동」 한 줄.
 * [badge] 는 스타레일 장신구 세트만 「장신구」.
 */
data class ArtifactSetGroup(
    val name: String,
    val count: Int,
    val effects: List<EnkaSetEffect>,
    val badge: String?,
    val artifacts: List<EnkaArtifact>,
)

/** 스타레일 장신구 부위(차원 구체 · 연결 매듭 — [hsrSlots] 끝 둘) — 유물 묶음 뒤에 둔다. */
private val ornamentSlots = hsrSlots.takeLast(2).toSet()

/**
 * 유물을 세트별로 묶는다. 매칭 키는 **세트 이름**(유물 [EnkaArtifact.setName] = 세트 [EnkaSet.name]).
 * 순서: 장착 수 내림차순 → 동률은 인게임 첫 부위 순 → 세트가 없는 1개짜리 맨 뒤. 스타레일은 유물 묶음 먼저, 장신구 묶음 나중.
 *
 * 묶을 수 없으면 null — 화면은 예전 모양(부위 순 목록 + 단계 줄)으로 그린다.
 * - 유물이 없거나, 세트 이름이 빈 유물이 있다(원신 Enka 쇼케이스는 세트 이름을 못 푼다).
 * - 세트 이름이 겹친다.
 * - 세트에 맞는 유물이 장착 수보다 적다(이름이 안 맞음).
 * - 세트 없이 남은 이름이 2개 이상이다(세트 정보가 빠졌음).
 */
fun artifactSetGroups(artifacts: List<EnkaArtifact>, sets: List<EnkaSet>): List<ArtifactSetGroup>? {
    if (artifacts.isEmpty() || artifacts.any { it.setName.isBlank() }) return null
    if (sets.map { it.name }.distinct().size != sets.size) return null
    val byName = artifacts.groupBy { it.setName }
    val matched = sets.map { s ->
        val arts = byName[s.name].orEmpty()
        if (arts.isEmpty() || arts.size < s.count) return null
        ArtifactSetGroup(s.name, arts.size, s.effects.sortedBy { it.pieces }, setKindBadge(s), arts)
    }
    val setNames = sets.mapTo(HashSet()) { it.name }
    val singles = byName.filterKeys { it !in setNames }.map { (name, arts) ->
        if (arts.size > 1) return null
        val ornament = arts[0].slot in ornamentSlots
        ArtifactSetGroup(name, 1, listOf(EnkaSetEffect(2, "", false)), if (ornament) "장신구" else null, arts)
    }
    val firstIndex = { g: ArtifactSetGroup -> artifacts.indexOfFirst { it === g.artifacts[0] } }
    val ordered = matched.sortedWith(compareByDescending<ArtifactSetGroup> { it.count }.thenBy(firstIndex)) +
        singles.sortedBy(firstIndex)
    // 안정 정렬 — 유물 묶음 순서를 지킨 채 장신구 묶음만 뒤로.
    return ordered.sortedBy { it.artifacts[0].slot in ornamentSlots }
}

/** 효과 줄 왼쪽 라벨 — 「2세트」. */
fun setEffectLabel(e: EnkaSetEffect): String = "${e.pieces}세트"

/** 효과 줄 문장 — 미발동인데 문장이 없으면 「미발동」 한 단어. */
fun setEffectText(e: EnkaSetEffect): String = if (e.text.isBlank() && !e.active) "미발동" else e.text

/** 효과 줄 접근성 — 「2세트 발동, 효과…」 · 「4세트 미발동」(문장이 있으면 뒤에 붙인다). */
fun setEffectA11y(e: EnkaSetEffect): String {
    val head = "${e.pieces}세트 ${if (e.active) "발동" else "미발동"}"
    return if (e.text.isBlank()) head else "$head, ${e.text}"
}

/** 세트 머리 오른쪽 — 「4개 장착」. */
fun setCountLabel(g: ArtifactSetGroup): String = "${g.count}개 장착"
