package com.gatcha.log.ui.game.hoyoland

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.data.HoyolandEntry
import com.gatcha.log.data.HoyolandEvent
import com.gatcha.log.data.HoyolandPhase
import com.gatcha.log.ui.components.GldsBandColor
import com.gatcha.log.ui.components.GldsHairColor
import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.ui.components.GldsFloatingBar
import com.gatcha.log.ui.components.GldsFloatingBarIcon
import com.gatcha.log.ui.components.GldsFloatingBarPill
import com.gatcha.log.ui.components.GlgLineIcons
import com.gatcha.log.ui.game.HoyolandHairline
import com.gatcha.log.ui.game.hoyoReadable
import com.gatcha.log.ui.theme.LocalAccent
import com.gatcha.log.ui.theme.LocalAccentDeep
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary
import com.gatcha.log.ui.theme.toColor

// GLDS 회색 단계 — 가이드 토큰 값(다른 부품 파일에도 같은 값이 private 으로 있다).
internal val HoyoInk2 = Color(0xFF4A5159)      // 보조 진한 글자
internal val HoyoChevron = Color(0xFFA7B1AE)   // 셰브론 · 레일 빈 점 테
internal val HoyoTrack = Color(0xFFEDEFF3)     // 진행 막대 트랙 · 레일 선
private val HoyoEmptyCell = Color(0xFFE3E5EA)  // 날 막대 빈 칸

/**
 * 히어로 크기 단계 — 상세 · 게임정보 탭 섹션 · 홈이 같은 히어로를 크기만 바꿔 쓴다(12/1 Mia, 시안 「호요랜드 섹션」).
 * iOS `HoyolandHeroScale` 과 같은 값.
 */
internal class HoyolandHeroScale(
    /** 큰 숫자 · 단위 글자 크기, 숫자 → 단위 사이, 상태 줄 → 숫자 간격, 숫자 줄 높이 · 자간. */
    val number: TextUnit, val unit: TextUnit, val numberGap: Dp, val numberTop: Dp,
    val numberLine: TextUnit, val numberTracking: TextUnit,
    /** 숫자 → 장소(개막 전) · 숫자 → 무대 제목 · 메타 → 진행 막대. */
    val placeTop: Dp, val stageTop: Dp, val progressTop: Dp,
    /** 입장 줄 · 지도 · 공식 두 칸 · 공지까지 그리는가 — 홈은 숫자 아래 한 줄로 끝난다. */
    val full: Boolean = true,
    /** 종료 「행사가 끝났어요」 · 요약 3칸 — 상세만. */
    val endSummary: Boolean = false,
) {
    companion object {
        val Detail = HoyolandHeroScale(64.sp, 16.sp, 8.dp, 20.dp, 64.sp, (-1).sp, placeTop = 12.dp, stageTop = 12.dp, progressTop = 16.dp, endSummary = true)
        val Section = HoyolandHeroScale(40.sp, 16.sp, 4.dp, 16.dp, 40.sp, (-0.5).sp, placeTop = 8.dp, stageTop = 12.dp, progressTop = 16.dp)
        val Home = HoyolandHeroScale(26.sp, 15.sp, 4.dp, 14.dp, 30.sp, 0.sp, placeTop = 6.dp, stageTop = 8.dp, progressTop = 12.dp, full = false)
    }
}

/**
 * 호요랜드 히어로 — 흰 바탕 · 좌우 20 · 아래 20(27.60.0 개편, 시안 NP1~NP4).
 *
 * 상태 줄(점 · 단계 · 보조 · 행사 날 막대) → 큰 숫자 → 그 아래 단계별 한 덩이.
 * 예매 · 시간표 버튼은 히어로에 두지 않는다 — 떠 있는 바([HoyolandFloatingBar])가 맡는다.
 * 진행 중에만 지도 · 공식 사이트 두 칸이 히어로 맨 아래에 선다. 어드민 공지가 있으면 단계와 상관없이 맨 아래 한 줄([HoyolandHeroNotice]).
 */
@Composable
fun HoyolandHero(
    e: HoyolandEvent,
    /** 내 입장권 — 개막 전 「내 입장」 · 진행 중 「오늘 입장」 줄이 읽는다. 비면 그 줄이 없다. */
    entry: HoyolandEntry = HoyolandEntry(),
    onMap: () -> Unit,
    onOfficial: () -> Unit,
    /** 지금 시각 — 페이지가 1분마다 갱신해 넘긴다(남은 분 · 진행 막대 · 단계 전환). */
    now: Long = System.currentTimeMillis(),
) {
    // 위 16 — 시안 PNG 기준(헤더 아래 8 + 상태 줄 위 8).
    Column(Modifier.fillMaxWidth().background(Color.White).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)) {
        HoyolandHeroBody(e, entry, onMap, onOfficial, now, HoyolandHeroScale.Detail)
    }
}

/**
 * 히어로 본문 — 상태 줄 → 큰 숫자 → 단계별 덩이(→ 공지). 바깥 틀(여백 · 바탕)은 부르는 쪽이 준다(Column 안에서 부른다).
 * 상세 [HoyolandHero] · 게임정보 탭 `HoyolandSection` · 홈 `DashHoyolandCard` 가 [scale] 만 바꿔 같이 쓴다.
 */
@Composable
internal fun HoyolandHeroBody(
    e: HoyolandEvent,
    entry: HoyolandEntry = HoyolandEntry(),
    onMap: () -> Unit = {},
    onOfficial: () -> Unit = {},
    now: Long,
    scale: HoyolandHeroScale,
) {
    val phase = e.phase(now)
    HeroStatusRow(e, phase, now)
    when {
        phase.isBeforeEvent -> HeroBefore(e, entry, now, scale)
        phase.isEventLive -> HeroLive(e, entry, onMap, onOfficial, now, scale)
        else -> HeroOff(e, phase, now, scale)
    }
    // 종료 · 일정 미정은 HeroOff 가 자기 자리(요약 3칸 아래)에 이미 건다.
    if (scale.full && !phase.isOffSeason) HoyolandHeroNotice(e.topNotice(now))
}

/** 상태 줄 — 점 8 + 단계 14 Bold + 보조 14 + 오른쪽 끝 행사 날 막대. */
@Composable
private fun HeroStatusRow(e: HoyolandEvent, phase: HoyolandPhase, now: Long) {
    val accent = LocalAccent.current
    val deep = LocalAccentDeep.current
    val label = when (phase) {
        // 내일 개막도 「개막 전」 — 며칠 남았는지는 큰 숫자가 말한다(27.60.0 Mia).
        HoyolandPhase.UPCOMING, HoyolandPhase.TOMORROW -> "개막 전"
        HoyolandPhase.TODAY, HoyolandPhase.ONGOING -> "진행 중"
        HoyolandPhase.ENDED -> "종료"
        HoyolandPhase.TBA -> "일정 미정"
    }
    val off = phase.isOffSeason
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val dot = Modifier.size(8.dp)
        when {
            phase.isBeforeEvent -> Box(dot.background(Color.White, CircleShape).border(2.dp, deep, CircleShape))
            // 옅은 테 3 은 자리를 먹지 않는다(시안 box-shadow) — 점 뒤에 그린다.
            phase.isEventLive -> Box(
                dot.drawBehind { drawCircle(accent.copy(alpha = 0.12f), radius = size.minDimension / 2 + 3.dp.toPx()) }
                    .background(deep, CircleShape),
            )
            else -> Box(dot.background(TextSecondary, CircleShape))
        }
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (off) HoyoInk2 else deep)
        Spacer(Modifier.width(8.dp))
        Text(
            e.heroStatusDetail(now), fontSize = 14.sp, color = HoyoInk2,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        // 일정 미정 · 6일을 넘는 행사는 0 — 막대를 숨긴다(12/1 Mia, Shared).
        val cells = e.heroDayCells(now)
        if (cells > 0) {
            val filled = e.heroDaysFilled(now)
            val on = if (phase.isEventLive) deep else TextSecondary
            Spacer(Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(cells) { i ->
                    Box(Modifier.size(width = 14.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(if (i < filled) on else HoyoEmptyCell))
                }
            }
        }
    }
}

/** 큰 숫자 줄 — 숫자 Bold(고정폭) + 단위 SemiBold #4A5159, 밑선 맞춤. 크기 · 사이는 [scale](상세 64 · 섹션 40 · 홈 26). */
@Composable
private fun HeroBigNumber(number: String, unit: String, color: Color, scale: HoyolandHeroScale) {
    Spacer(Modifier.height(scale.numberTop))
    Row {
        Text(
            number,
            fontSize = scale.number, fontWeight = FontWeight.Bold, color = color,
            letterSpacing = scale.numberTracking, lineHeight = scale.numberLine,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.alignByBaseline(),
        )
        Spacer(Modifier.width(scale.numberGap))
        Text(unit, fontSize = scale.unit, fontWeight = FontWeight.SemiBold, color = HoyoInk2, modifier = Modifier.alignByBaseline())
    }
}

/** 개막 전 — 남은 날 · 장소 · 내 입장. 날짜는 상태 줄이 말하므로 아래 줄은 장소만(12/1). */
@Composable
private fun HeroBefore(e: HoyolandEvent, entry: HoyolandEntry, now: Long, scale: HoyolandHeroScale) {
    HeroBigNumber("${e.daysUntilStart(now)}", "일 뒤 개막", LocalAccentDeep.current, scale)
    if (e.venueRowLabel.isNotBlank()) {
        Spacer(Modifier.height(scale.placeTop))
        Text(
            e.venueRowLabel,
            fontSize = 14.sp, color = HoyoInk2, lineHeight = 20.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    if (!scale.full) return
    val first = e.nextEntryYmd(entry, now)
    if (first.isNotEmpty()) {
        val others = e.entryDayCount(entry) - 1
        Spacer(Modifier.height(12.dp))
        HeroEntryLine("내 입장", "${e.dayTabLabel(first)} ${e.entryGroupTime(entry, first)}", if (others > 0) "외 ${others}일" else "")
    }
}

/** 진행 중 — 지금 무대 · 다음 무대 · 무대 없음 셋 중 하나 + 오늘 입장 + 지도 · 공식 두 칸. */
@Composable
private fun HeroLive(e: HoyolandEvent, entry: HoyolandEntry, onMap: () -> Unit, onOfficial: () -> Unit, now: Long, scale: HoyolandHeroScale) {
    val deep = LocalAccentDeep.current
    val live = e.liveStageSlot(now)
    // 다음 무대 — 60분 미만은 남은 분, 그 이상(무대 사이 · 아침 첫 무대 전)은 시각 「09:00 다음 무대」(Shared).
    val next = if (live == null) e.nextStageWait(now) else null
    when {
        live != null -> {
            val (fill, ink) = stageInk(e, live.slot.game)
            HeroBigNumber("${live.remainMin}", "분 남음", ink, scale)
            HeroStageText(live.slot.title, listOf(live.rangeLabel, live.slot.game, e.nextStageSlot(now)?.let { "다음 ${it.slot.time}" }.orEmpty()), scale)
            Spacer(Modifier.height(scale.progressTop))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(HoyoTrack)) {
                Box(Modifier.fillMaxWidth(live.progress.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(fill))
            }
        }
        next != null -> {
            HeroBigNumber(next.number, next.unit, TextPrimary, scale)
            HeroStageText(next.slot.slot.title, listOf(next.slot.rangeLabel, next.slot.slot.game, e.stageSlotAfterNext(now)?.let { "이후 ${it.slot.time}" }.orEmpty()), scale)
        }
        else -> HeroBigNumber("${e.dayOrdinal(now)}", "일차", deep, scale)
    }
    if (!scale.full) return
    if (live != null || next != null) {
        val mine = e.entryGroupTime(entry, e.todayEventYmd(now))
        if (mine.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            HeroEntryLine("오늘 입장", mine, "")
        }
    }
    val hasMap = e.mapUrl.isNotBlank()
    val hasOfficial = e.officialUrl.isNotBlank()
    if (hasMap || hasOfficial) {
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasMap) HeroLink(GlgLineIcons.Pin, "지도", e.venueTicketLabel, Modifier.weight(1f), onMap)
            if (hasOfficial) HeroLink(GlgLineIcons.Globe, "공식 사이트", "공지 · 입장 안내", Modifier.weight(1f), onOfficial)
        }
    }
}

/** 무대 원색(점 · 막대)과 흰 바탕 글자색(대비 4.5). 공통 무대면 강조색 · 짙은 강조색. */
@Composable
private fun stageInk(e: HoyolandEvent, game: String): Pair<Color, Color> {
    val raw = e.stageColor(game)
    return if (raw == 0L) LocalAccent.current to LocalAccentDeep.current
    else raw.toColor() to hoyoReadable(raw.toColor())
}

/** 무대 제목 15 SemiBold → 4 → 「시각 · 게임 · 다음」 13. 홈은 제목 한 줄 말줄임. */
@Composable
private fun HeroStageText(title: String, meta: List<String>, scale: HoyolandHeroScale) {
    Spacer(Modifier.height(scale.stageTop))
    Text(
        title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, lineHeight = 21.sp,
        maxLines = if (scale.full) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        meta.filter { it.isNotBlank() }.joinToString(" · "),
        fontSize = 13.sp, color = HoyoInk2,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
    )
}

/** 「🎫 내 입장 10.2(토) B조 10:30 외 1일」 — 값만 짙은 강조색 Bold. */
@Composable
private fun HeroEntryLine(label: String, value: String, tail: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(GlgLineIcons.Ticket, contentDescription = null, tint = HoyoInk2, modifier = Modifier.size(16.dp))
        Text(label, fontSize = 14.sp, color = HoyoInk2)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalAccentDeep.current)
        if (tail.isNotEmpty()) Text(tail, fontSize = 14.sp, color = HoyoInk2)
    }
}

/** 지도 · 공식 사이트 한 칸 — 높이 56 · 반경 16 · 흰 원 32 + 이름 → 1 → 설명 #4A5159(면 #F2F4F6 위 대비 4.5). */
@Composable
private fun HeroLink(icon: ImageVector, name: String, desc: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(56.dp).clip(RoundedCornerShape(16.dp)).background(GldsBandColor).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = LocalAccentDeep.current, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
            Spacer(Modifier.height(1.dp))
            Text(desc, fontSize = 12.sp, color = HoyoInk2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 종료 — 「행사가 끝났어요」 · 요약 3칸(상세만) · 공지. 일정 미정은 공지만. */
@Composable
private fun HeroOff(e: HoyolandEvent, phase: HoyolandPhase, now: Long, scale: HoyolandHeroScale) {
    if (phase == HoyolandPhase.ENDED && scale.endSummary) {
        Spacer(Modifier.height(18.dp))
        Text("행사가 끝났어요", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = TextPrimary, lineHeight = 36.sp)
        val stages = e.days.sumOf { it.slots.size }
        val stats = listOf(
            "기간" to if (e.dayCount > 0) "${e.dayCount}일" else "",
            "무대" to if (stages > 0) "${stages}편" else "",
            "참여 게임" to if (e.lineup.isNotEmpty()) "${e.lineup.size}개" else "",
        ).filter { it.second.isNotEmpty() }
        if (stats.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            HoyolandStatCells(stats, cellGap = 16.dp, vertical = 14.dp, labelGap = 4.dp, valueSize = 17.sp)
        }
    }
    if (scale.full) HoyolandHeroNotice(e.topNotice(now))
}

/**
 * 히어로 공지 줄 — 회색 원 36 + 종 18 + 12 + 문구 14(줄간 1.45), 위 18. 공지가 비면 없다.
 * 모든 단계가 같은 부품을 쓴다 — 개막 전은 「내 입장」(없으면 장소) 아래, 진행 중은 지도 · 공식 두 칸 아래, 종료 · 일정 미정은 요약 아래.
 */
@Composable
private fun HoyolandHeroNotice(notice: String) {
    if (notice.isEmpty()) return
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(GldsBandColor, CircleShape), contentAlignment = Alignment.Center) {
            Icon(GlgLineIcons.Bell, contentDescription = null, tint = HoyoInk2, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        HoyolandListText(notice, fontSize = 14.sp, color = TextPrimary, lineHeight = 20.3.sp, modifier = Modifier.weight(1f))
    }
}

/**
 * 라벨 / 값 칸 줄 — 위아래 헤어라인, 칸 사이 세로 헤어라인, 첫 칸 왼쪽 여백 0.
 * 히어로 종료 요약 3칸과 「지난 행사」 관람객 · 티켓 2칸이 같이 쓴다.
 */
@Composable
internal fun HoyolandStatCells(
    cells: List<Pair<String, String>>,
    cellGap: Dp,
    vertical: Dp,
    labelGap: Dp,
    valueSize: TextUnit,
) {
    Column(Modifier.fillMaxWidth()) {
        GldsHairline()
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            cells.forEachIndexed { i, (label, value) ->
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(GldsHairColor))
                Column(Modifier.weight(1f).padding(start = if (i == 0) 0.dp else cellGap, top = vertical, bottom = vertical)) {
                    Text(label, fontSize = 12.sp, color = TextSecondary)
                    Spacer(Modifier.height(labelGap))
                    Text(value, fontSize = valueSize, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
            }
        }
        GldsHairline()
    }
}

/**
 * 떠 있는 바 — 메인 페이지에만(27.60.0, 시안 NP1~NP3). 굿즈 장바구니 바와 같은 틀([GldsFloatingBar]).
 * 개막 전은 예매(문구 · 켜짐은 Shared [HoyolandEvent.ticketBar]), 진행 중은 지금 · 다음 무대와 시간표.
 * 종료 · 일정 미정에는 서지 않는다(호출부가 지난 회차도 뺀다).
 */
@Composable
fun HoyolandFloatingBar(
    e: HoyolandEvent,
    onTicket: () -> Unit,
    onMap: () -> Unit,
    onOfficial: () -> Unit,
    onStage: () -> Unit,
    /** 지금 시각 — 페이지가 1분마다 갱신해 넘긴다. */
    now: Long = System.currentTimeMillis(),
) {
    val phase = e.phase(now)
    if (!phase.isBeforeEvent && !phase.isEventLive) return
    val deep = LocalAccentDeep.current
    var dot: Color? = null
    var progress: Pair<Float, Color>? = null
    val kicker: String
    val kickerColor: Color
    val title: String
    var canBuy = false
    if (phase.isBeforeEvent) {
        val bar = e.ticketBar(now)
        kicker = bar.kicker
        kickerColor = HoyoInk2
        title = bar.title
        canBuy = bar.enabled
    } else {
        val live = e.liveStageSlot(now)
        val next = if (live == null) e.nextStageWait(now) else null
        when {
            live != null -> {
                val (fill, ink) = stageInk(e, live.slot.game)
                dot = fill
                progress = live.progress.coerceIn(0f, 1f) to fill
                kicker = "지금 무대 · ${live.remainMin}분 남음"
                kickerColor = ink
                title = live.slot.title
            }
            next != null -> {
                kicker = next.kicker
                kickerColor = deep
                title = next.slot.slot.title
            }
            else -> {
                kicker = "${e.dayOrdinal(now)}일차"
                kickerColor = HoyoInk2
                title = "오늘 시간표"
            }
        }
    }
    GldsFloatingBar(
        overlay = {
            progress?.let { (p, c) ->
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(HoyoTrack))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(p).height(3.dp).background(c))
            }
        },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                dot?.let {
                    Box(Modifier.size(8.dp).background(it, CircleShape))
                    Spacer(Modifier.width(6.dp))
                }
                Text(kicker, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = kickerColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(2.dp))
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    ) {
        if (phase.isBeforeEvent) {
            if (e.mapUrl.isNotBlank()) GldsFloatingBarIcon(GlgLineIcons.Pin, "지도", onMap)
            if (e.officialUrl.isNotBlank()) GldsFloatingBarIcon(GlgLineIcons.Globe, "공식 사이트", onOfficial)
            GldsFloatingBarPill(GlgLineIcons.Ticket, "예매", canBuy, onTicket)
        } else {
            GldsFloatingBarPill(GlgLineIcons.Calendar, "시간표", true, onStage)
        }
    }
}

/**
 * 참여 게임 — 히어로에 딸려 있던 것을 **독립 섹션**으로 뺐다(명세 §4 LINEUP).
 *
 * 칩 한 줄에서 **세로 목록**으로 바꿨다. 칩은 다섯 칸을 393dp 에 욱여넣느라 글자가 9.5sp 까지
 * 내려갔고, 무엇보다 게임마다 다른 **테마**(`달빛에 전하는 세레나데`)를 걸 자리가 없었다 —
 * config 가 들고 있는데 화면 어디에도 안 뜨던 값이다. "어느 게임이 오나" 다음 질문이
 * "그 게임이 뭘 들고 오나" 인데 거기서 끊겨 있었다.
 *
 * 줄마다 왼쪽 색 막대가 게임을 가른다. **행사 중에는 지금 무대를 하는 게임 줄만 그 게임색 6% 면이 깔리고
 * 나머지는 회색 글자로 흐려져** 목록이 곧 현재 상태가 된다(부제도 테마에서 무대 상태로 바뀐다).
 */
@Composable
fun HoyolandLineupSection(
    e: HoyolandEvent,
    /** 지금 시각 — 페이지가 1분마다 갱신해 넘긴다(지금 무대 줄이 바뀐다). */
    now: Long = System.currentTimeMillis(),
    onOpenGame: (String) -> Unit,
) {
    if (e.lineup.isEmpty()) return
    val liveGame = e.liveStageGame(now)
    // 카드를 걷었다(10/1) — 섹션이 화면 폭이라 좌우 20 은 여기서 직접 둔다. 줄은 화면 끝까지 닿아야
    // 지금 무대 줄의 옅은 게임색 면이 가장자리까지 깔린다(호출부는 위아래 여백만 준다).
    // 섹션 머리는 GLDS 부품 — 제목 → 첫 줄 14(시안 NP), 오른쪽 보조는 게임 수.
    com.gatcha.log.ui.components.GldsSection(
        title = "참여 게임", top = 0.dp, bottom = 0.dp,
        trailing = { Text("${e.lineup.size}개 게임", fontSize = 12.sp, color = TextSecondary) },
    ) {}
    Column(Modifier.fillMaxWidth()) {
        e.lineup.forEachIndexed { i, item ->
            if (i > 0) Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(1.dp).background(HoyolandHairline))
            HoyolandLineupRow(item, e, liveGame, now) { onOpenGame(item.url) }
        }
    }
}

/**
 * 참여 게임 한 줄 — 색 막대 3 × 28 + 게임명 15 SemiBold / 부제 12(위 2). 좌우 20 · 위아래 12.
 *
 * 부제는 단계에 따라 갈린다. 행사 전에는 **테마**, 행사 중에는 **오늘 그 게임의 무대 상태**
 * ([HoyolandEvent.lineupStatusOf]). 같은 자리가 그때그때 답할 질문에 답한다.
 * 흐린 줄(지금 무대가 아닌 게임)은 이름 · 부제 모두 #6C727A(대비 4.5). 공지 주소가 있으면 줄을 눌러 게임 공지로 간다.
 */
@Composable
private fun HoyolandLineupRow(
    item: com.gatcha.log.data.HoyolandLineup,
    e: HoyolandEvent,
    liveGame: String,
    now: Long,
    onClick: () -> Unit = {},
) {
    val c = lineupColorOf(item)
    val live = liveGame.isNotBlank() && item.game == liveGame
    val dim = liveGame.isNotBlank() && !live
    // 공지 주소가 있는 게임만 눌린다 — 없는 줄까지 눌리는 척하면 눌러 보고 아무 일도 안 일어난다.
    val linked = item.url.isNotBlank()
    val status = e.lineupStatusOf(item.game, now)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (linked) Modifier.clickable { onClick() } else Modifier)
            .background(if (live) c.copy(alpha = 0.06f) else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 12.dp),   // 섹션 좌우 20 과 맞춘다(10/1)
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(28.dp).clip(RoundedCornerShape(2.dp)).background(c))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.game,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (dim) TextSecondary else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // 행사 중이면 무대 상태가 테마를 밀어낸다 — 현장에서 테마는 이미 아는 값이다.
            val caption = status.ifBlank { item.theme }
            if (caption.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(caption, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // 누름 단서 — 「둘러보기」 줄과 같은 꺾쇠(18 · #A7B1AE). 공지 주소가 없는 게임은 없다.
        if (linked) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = HoyoChevron, modifier = Modifier.size(18.dp))
        }
    }
}

/** 게임 색 — config 가 주면 그 값, 없으면 `GameData` 기본값. */
private fun lineupColorOf(item: com.gatcha.log.data.HoyolandLineup): Color =
    (if (item.colorArgb != 0L) item.colorArgb else com.gatcha.log.data.GameData.colorFor(item.game)).toColor()
