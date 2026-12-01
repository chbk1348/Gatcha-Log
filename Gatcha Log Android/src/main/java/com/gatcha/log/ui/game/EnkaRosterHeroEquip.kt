// 로스터(게임 정보 탭 한 줄 · 보유 캐릭터 목록 줄) · 상세 히어로 · 장비/성유물 그리기 — 등급색(Gold · Purple)을 같이 써서 한 파일에 둔다.
// 같은 패키지 GachaDashboardScreen.kt 에 같은 이름의 private 색이 있어 internal 로 열 수 없다. EnkaCharSection.kt 에서 옮겼다(27.52.0).
package com.gatcha.log.ui.game

import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.data.api.heroBadge
import com.gatcha.log.data.api.heroMeta
import com.gatcha.log.data.api.rankLine
import com.gatcha.log.data.api.weaponMeta
import com.gatcha.log.data.api.setKindBadge
import com.gatcha.log.data.api.ArtifactSetGroup
import com.gatcha.log.data.api.EnkaSetEffect
import com.gatcha.log.data.api.setCountLabel
import com.gatcha.log.data.api.setEffectA11y
import com.gatcha.log.data.api.setEffectLabel
import com.gatcha.log.data.api.setEffectText
import com.gatcha.log.data.api.EnkaArtifact
import com.gatcha.log.ui.components.GldsButton
import com.gatcha.log.ui.components.GldsSize
import com.gatcha.log.ui.components.GldsVariant
import com.gatcha.log.data.api.usesArtifactScore
import com.gatcha.log.data.api.rarityShort
import com.gatcha.log.data.api.maxLevelOf
import com.gatcha.log.data.api.specialBadge
import com.gatcha.log.data.api.rankTicks
import com.gatcha.log.data.api.rosterMeta
import com.gatcha.log.data.api.RANK_STEPS
import com.gatcha.log.data.api.isFullRank
import com.gatcha.log.data.api.hasFullRankShine
import com.gatcha.log.data.api.FULL_RANK_BADGE
import com.gatcha.log.data.api.FULL_RANK_HERO_DELAY_MS
import com.gatcha.log.data.api.FULL_RANK_HERO_END_MS
import com.gatcha.log.data.api.FULL_RANK_MOTES
import com.gatcha.log.data.api.FULL_RANK_MOTE_RISE
import com.gatcha.log.data.api.fullRankHeroSweep
import com.gatcha.log.data.api.fullRankMoteAlpha
import com.gatcha.log.data.api.fullRankMoteRise
import com.gatcha.log.data.api.fullRankMoteX
import com.gatcha.log.data.api.fullRankMoteY
import com.gatcha.log.data.api.fullRankShineSweep
import com.gatcha.log.data.api.fullRankShineWaitMs
import com.gatcha.log.ui.components.GldsBadgeTone
import com.gatcha.log.ui.theme.LocalReduceMotion
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import com.gatcha.log.data.api.RosterStanding
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gatcha.log.ui.components.GlgBadgeText
import com.gatcha.log.ui.components.GldsBadge
import com.gatcha.log.data.api.ArtifactScoring
import com.gatcha.log.data.api.CharArtifactScore
import com.gatcha.log.data.api.EnkaChar
import com.gatcha.log.data.api.EnkaStatLine
import com.gatcha.log.data.api.EnkaWeapon
import com.gatcha.log.data.api.WeaponRefinement
import com.gatcha.log.data.api.StatTok
import com.gatcha.log.ui.components.glgDetailContentTop
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary
private val Gold = Color(0xFFD8A12E)   // 5★
private val Purple = Color(0xFF9B6BD6) // 4★

/**
 * 로스터 한 줄 — 초상 + 이름만, 한 행에 최대 [ROSTER_SLOTS] 칸. **가로 스크롤 없음.**
 *
 * 예전엔 게임마다 2×2 큰 카드였다. 게임이 3개면 그것만으로 화면 세 개 분량이라
 * 아래 섹션(게임 일정·공지)이 한참 밀렸다. 한 줄로 눌러 스크롤을 3분의 1로 줄인다.
 * 인원이 칸보다 많으면 마지막 칸을 "+N"으로 바꿔 전체 페이지로 보낸다 —
 * 좌우로 밀어서 찾게 하지 않는다(밀 수 있다는 걸 알아채기 어렵고, 몇 명인지도 안 보인다).
 */
private const val ROSTER_SLOTS = 6

@Composable
internal fun RosterRow(
    chars: List<EnkaChar>,
    game: String,
    accent: Color,
    onOpenStats: (EnkaChar, String) -> Unit,
    onOpenAll: (String) -> Unit,
) {
    val overflow = chars.size > ROSTER_SLOTS
    // 넘치면 마지막 칸은 "+N" — 앞의 (칸-1)명만 보여준다.
    val shown = if (overflow) chars.take(ROSTER_SLOTS - 1) else chars.take(ROSTER_SLOTS)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // 칸 안에서 **가운데** — 예전엔 칸(Box) 기본 정렬(왼쪽 위)에 붙어, 여섯 칸이 모두 칸 폭의 남는
        // 만큼 왼쪽으로 쏠려 줄 끝에 빈 자리가 남았다(2026-09-28 지적).
        shown.forEach { c ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { RosterSlot(c, Modifier) { onOpenStats(c, game) } }
        }
        if (overflow) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { MoreSlot(chars.size - shown.size, accent) { onOpenAll(game) } }
        }
        // 인원이 칸보다 적어도 칸 폭은 고정 — 두 명뿐인 게임의 초상이 혼자 커지지 않게.
        repeat(ROSTER_SLOTS - shown.size - if (overflow) 1 else 0) { Spacer(Modifier.weight(1f)) }
    }
}

/** 한 칸 — 원형 초상 + 이름 두 줄. 그 외 정보(레벨·돌파)는 상세에서 본다. */
@Composable
private fun RosterSlot(c: EnkaChar, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val rarityColor = if (c.rarity >= 5) Gold else Purple
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(rarityColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            if (c.iconUrl != null) {
                AsyncImage(model = c.iconUrl, contentDescription = c.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                GlgBadgeText(c.name.take(1), fontSize = 17.sp, color = rarityColor)
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            c.name, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
            maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 11.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** 남은 인원 칸 — 누르면 전체 로스터 페이지로. */
@Composable
private fun MoreSlot(rest: Int, accent: Color, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("+$rest", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
        }
        Spacer(Modifier.height(5.dp))
        // 옆 칸 이름과 **같은 행 높이·정렬**이어야 첫 줄 기준선이 맞는다. 기본 행 높이를 그대로 두면
        // 9.5sp 글자에 붙는 여백이 달라 "전체"만 위아래로 어긋나 보인다(2026-08-05 지적).
        Text(
            "전체", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = accent,
            maxLines = 1, lineHeight = 11.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** 돌파 눈금 켜진 칸 · 꺼진 칸 — iOS `EnkaRankTicks` 와 같은 값. */
private val RankTickOn = Color(0xFF1A1C1E)
private val RankTickOff = Color(0xFFC8CBD3)

/** 풀돌파 글자(눈금 옆 숫자 · 히어로 돌파 줄) — 짙은 금(12/1). iOS 와 같은 값. */
private val FullRankText = Color(0xFF7A5810)

/** 풀돌파 상세 히어로 「풀돌」 뱃지 면 — 색 면 위라 불투명(12/1). */
private val FullRankHeroBadgeBg = Color(0xFFFAF2E2)

/** 풀돌파 빛 띠 가운데 색 rgba(255,244,214) — 양끝은 같은 색 투명. */
private val FullRankShineInk = Color(0xFFFFF4D6)

/**
 * 돌파 눈금 6칸 — 높이 4 · 칸 사이 2 · 반경 2, 켜짐 #1A1C1E · 꺼짐 #C8CBD3. 목록 줄은 폭 48, 상세 히어로는 96.
 * 풀돌파(6)면 여섯 칸 모두 등급 금 #D8A12E(12/1).
 * 칸 6개를 Box 로 세우지 않고 한 번에 그린다 — 줄마다 노드가 여섯씩 늘지 않게.
 */
@Composable
internal fun RankTickBar(on: Int, width: Dp, modifier: Modifier = Modifier) {
    val full = isFullRank(on)
    Box(
        modifier.size(width = width, height = 4.dp).drawBehind {
            val gap = 2.dp.toPx()
            val w = (size.width - gap * (RANK_STEPS - 1)) / RANK_STEPS
            val r = CornerRadius(2.dp.toPx())
            for (i in 0 until RANK_STEPS) {
                drawRoundRect(
                    if (full) Gold else if (i < on) RankTickOn else RankTickOff,
                    topLeft = Offset(i * (w + gap), 0f), size = Size(w, size.height), cornerRadius = r,
                )
            }
        },
    )
}

/**
 * 보유 캐릭터 한 줄(시안 F, 11/30) — 초상 48 · 이름(+특별 뱃지) · 「속성 · 등급」 · 오른쪽 「Lv.90」 + 돌파 눈금 6칸 · 숫자.
 *
 * 높이는 고정하지 않는다 — 줄마다 따로 서니 이름이 두 줄인 줄만 길어져도 어긋날 격자가 없다.
 * 이름은 줄 제한 없이 다 보이고 어절에서 접는다(자르지도 「…」도 없음). 뱃지는 이름 바로 옆 6, 자리가 없으면 뱃지째 다음 줄(줄 사이 6).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RosterListRow(
    c: EnkaChar,
    game: String,
    /** 풀돌파 빛의 공유 시계 — null 이면 빛 없음(속성 연출 꺼짐 · 동작 줄이기). 5성 · S급 풀돌파 줄만 쓴다. */
    shine: FullRankShineClock? = null,
    onClick: () -> Unit,
) {
    val base = elementColor(c.element)
    // 스크롤 중 매 줄에서 색을 다시 섞지 않는다.
    val ink = remember(base) { lerp(base, Color.Black, 0.62f) }
    val badge = specialBadge(game, c)
    val on = rankTicks(c.rank)
    val full = isFullRank(c.rank)
    val shineClock = shine?.takeIf { hasFullRankShine(c.rarity, c.rank) }
    // 이 줄이 화면에 붙어 있는 동안만 시계를 붙든다 — LazyColumn 이 화면 밖 줄을 내리면 놓는다.
    if (shineClock != null) DisposableEffect(shineClock) {
        shineClock.users++
        onDispose { shineClock.users-- }
    }
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            // 초상은 읽지 않는다 — 옆 이름 글자가 읽는다(아이콘 설명 · 첫 글자 폴백이 겹쳐 들렸다).
            // 풀돌파 금테는 48 바깥에 흰 2 + 금 2 — 자르기(clip) 앞에서 그려 줄 높이 · 간격이 그대로다.
            Modifier.size(48.dp)
                .then(if (full) Modifier.fullRankRingOutside() else Modifier)
                .clip(CircleShape).background(base.copy(alpha = 0.16f))
                .then(if (shineClock != null) Modifier.fullRankListShine(shineClock) else Modifier)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            if (c.iconUrl != null) {
                AsyncImage(model = c.iconUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                GlgBadgeText(c.name.take(1), fontSize = (48 * 0.38f).sp, color = ink)
            }
        }
        Column(Modifier.weight(1f)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Phrase 는 API 33+ 만 어절에서 접는다 — 미만은 기본 줄바꿈.
                Text(
                    c.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, lineHeight = 20.sp,
                    style = LocalTextStyle.current.copy(lineBreak = LineBreak.Simple.copy(wordBreak = LineBreak.WordBreak.Phrase)),
                )
                // 뱃지는 한 덩어리 — 자리가 없으면 둘이 함께 다음 줄로(iOS ViewThatFits 와 같은 구성, 12/1).
                if (badge != null || full) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (badge != null) GldsBadge(badge)
                    if (full) GldsBadge(FULL_RANK_BADGE, tone = GldsBadgeTone.Gold)
                }
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (c.element.isNotBlank()) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(base))
                    Spacer(Modifier.width(4.dp))
                }
                Text(rosterMeta(game, c), fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(
            Modifier.widthIn(min = 76.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Lv.${c.level}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                RankTickBar(on, 48.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    "$on", fontSize = 12.sp, maxLines = 1,
                    color = if (full) FullRankText else TextSecondary,
                    fontWeight = if (full) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

/**
 * 목록 풀돌파 빛의 **공유 시계**(12/1) — 화면 하나에 하나. 빛을 그리는 줄이 하나라도 붙어 있을 때만 프레임을 받고,
 * 띠가 지나가지 않는 대기 구간(주기의 80% 앞 · 92% 뒤)은 프레임 없이 기다린다. 줄은 [sweep] 을 그리기 단계에서만 읽는다(재구성 없음).
 * 앱이 뒤로 가면 Compose 프레임 시계가 멈춰 같이 선다. iOS `FullRankShineClock` 과 같은 계산(Shared `fullRankShineSweep`).
 */
@Stable
internal class FullRankShineClock {
    var users by mutableIntStateOf(0)
    val sweep = mutableFloatStateOf(0f)
}

@Composable
internal fun rememberFullRankShineClock(): FullRankShineClock {
    val clock = remember { FullRankShineClock() }
    LaunchedEffect(clock) {
        while (true) {
            snapshotFlow { clock.users > 0 }.first { it }
            while (clock.users > 0) {
                val now = withFrameMillis { it }
                val wait = fullRankShineWaitMs(now)
                if (wait > 0) {
                    clock.sweep.floatValue = 0f
                    delay(wait)
                } else {
                    clock.sweep.floatValue = fullRankShineSweep(now)
                }
            }
            clock.sweep.floatValue = 0f
        }
    }
    return clock
}

/** 목록 풀돌파 초상 테 — 48 바깥에 흰 2 + 금 2(레이아웃 크기는 그대로). iOS 와 같은 값. */
private fun Modifier.fullRankRingOutside(): Modifier = drawWithCache {
    val w = 2.dp.toPx()
    val stroke = Stroke(w)
    val r = size.minDimension / 2
    onDrawBehind {
        drawCircle(Color.White, radius = r + w / 2, style = stroke)
        drawCircle(Gold, radius = r + w * 1.5f, style = stroke)
    }
}

/** 목록 빛 — 초상 위를 띠(폭 40% · -60% → 130%)가 훑는다. 붓은 크기마다 한 번만 만든다. */
private fun Modifier.fullRankListShine(clock: FullRankShineClock): Modifier = drawWithCache {
    val bandW = size.width * 0.4f
    val brush = shineBrush(bandW, 0.75f)
    onDrawWithContent {
        drawContent()
        drawShineBand(clock.sweep.floatValue, -0.6f, 1.3f, bandW, brush)
    }
}

private fun shineBrush(bandW: Float, peak: Float): Brush =
    Brush.horizontalGradient(
        listOf(FullRankShineInk.copy(alpha = 0f), FullRankShineInk.copy(alpha = peak), FullRankShineInk.copy(alpha = 0f)),
        startX = 0f, endX = bandW,
    )

/**
 * 빛 띠 하나 — 왼쪽 끝이 폭의 [from] → [to] 로 가고, 높이 140%(위 -20%) · 12° 기울기. [p] 가 0 이하 · 1 이상이면 그리지 않는다.
 * 자르기는 부르는 쪽 몫(초상 원). iOS `drawFullRankShine` 과 같은 값.
 */
private fun DrawScope.drawShineBand(p: Float, from: Float, to: Float, bandW: Float, brush: Brush) {
    if (p <= 0f || p >= 1f) return
    val h = size.height
    translate(left = size.width * (from + (to - from) * p)) {
        rotate(12f, pivot = Offset(bandW / 2, h / 2)) {
            drawRect(brush, topLeft = Offset(0f, -0.2f * h), size = Size(bandW, 1.4f * h))
        }
    }
}

/** 상세 금빛 입자 — 초상 중심 기준 자리에서 70 위로 떠오르며 사라진다(지름 5 · 크기 0.6 → 1). iOS 와 같은 값. */
private fun DrawScope.drawFullRankMotes(ms: Long) {
    val r = 2.5.dp.toPx()
    for (i in 0 until FULL_RANK_MOTES) {
        val rise = fullRankMoteRise(i, ms)
        if (rise < 0f) continue
        drawCircle(
            Gold,
            radius = r * (0.6f + 0.4f * rise),
            center = Offset(
                center.x + fullRankMoteX(i).dp.toPx(),
                center.y + (fullRankMoteY(i) - FULL_RANK_MOTE_RISE * rise).dp.toPx(),
            ),
            alpha = fullRankMoteAlpha(i, ms),
        )
    }
}

/** 히어로 위 보조 글자(점수 라벨 · 메타 · 돌파 줄) — 색 면 위라 #6C727A 보다 한 단 짙게. 무기 특성 문장도 같은 색. */
private val HeroSubText = Color(0xFF4A5159)

/** 장비 아이콘 타일 면 — 띠와 같은 회색. */
private val EquipTileBg = Color(0xFFF2F4F6)

/** 유효가 아닌 부옵 — 유효옵션을 정했을 때만 흐린다. */
private val SubDimText = Color(0xFFA7B1AE)

/**
 * 히어로(상세 B안, 11/30) — 원소색을 흰색에 82% 섞은 단색 한 장, 상태바 밑까지. **중앙 정렬.**
 * 링 148(선 6 · 트랙 흰색 70% · 진행 #1A1C1E, 12시부터) · 초상 120 · 점수 라벨 · 이름 24 Bold · 메타 줄 + 뱃지 · 돌파 눈금 96 · 돌파 줄.
 * 젠레스 · 미공개(detailed=false)는 링 · 점수 라벨 없이 초상 120 자리만. 그라데이션 · 아래 반경 · 광채 · 휘장 · 알약 · 요약 줄은 걷었다.
 * iOS `hero(topInset:)` 와 같은 값.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CharHero(
    c: EnkaChar,
    game: String,
    score: CharArtifactScore,
    standing: RosterStanding,
    /** 화면 강조에 쓰는 유효옵션 — 비면(스타레일 판정 불가) 점수 라벨이 「점수 기준을 정해 주세요」. */
    keySet: Set<StatTok>,
    elementFxEnabled: Boolean,
    /** 원신은 국가, 스타레일은 진영. 젠레스는 [EnkaChar.camp] 를 쓴다. */
    camp: String? = null,
    modifier: Modifier = Modifier,
) {
    val base = elementColor(c.element)
    val surface = lerp(base, Color.White, 0.82f)
    // 첫 글자 폴백 색 — 원소색을 검정 쪽으로 눌러 같은 계열을 유지한다(목록과 같은 규칙).
    val ink = lerp(base, Color.Black, 0.62f)
    val rarityColor = if (c.rarity >= 5) Gold else Purple
    // 젠레스는 유물 점수를 쓰지 않고, 미공개는 잴 유물이 없다 — 둘 다 링 · 라벨이 빠진다.
    val scored = usesArtifactScore(game) && c.detailed
    val progress = if (scored) ArtifactScoring.excellenceProgress(score.average, score.metric).toFloat() else 0f
    val badge = heroBadge(game, c, camp)
    val full = isFullRank(c.rank)
    // 연출(속성 · 풀돌파 빛)은 설정이 켜지고 동작 줄이기가 꺼졌을 때만(12/1).
    val fxOn = elementFxEnabled && !LocalReduceMotion.current
    val fullFx = full && fxOn
    // 풀돌파 빛 시계 — 상세가 뜬 뒤 흐른 ms, -1 이면 그리지 않는다. 그리기 단계에서만 읽는다.
    val fullFxMs = remember(c.id) { mutableLongStateOf(-1L) }
    if (fullFx) LaunchedEffect(c.id) {
        val start = withFrameMillis { it }
        delay(FULL_RANK_HERO_DELAY_MS.toLong())
        while (true) {
            val e = withFrameMillis { it } - start
            if (e >= FULL_RANK_HERO_END_MS) break
            fullFxMs.longValue = e
        }
        fullFxMs.longValue = -1L
    }

    // 연출 기준점 — 히어로 상단과 초상 중심의 실제 화면 좌표. 둘 다 재서 뺀다.
    var heroTopRootY by remember { mutableFloatStateOf(0f) }
    var portraitCenterRootY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier
            .fillMaxWidth()
            .background(surface)
            .onGloballyPositioned { heroTopRootY = it.positionInRoot().y },
    ) {
        // 속성 연출 — 켜면 진입할 때 한 번 재생하고, 꺼도 **정적 테두리**는 남긴다.
        //
        // ⚠️ 초상 중심 y 는 계산하지 않고 **잰다.** 링 유무로 초상 자리가 달라지고(148 · 120) 히어로 구성이
        // 바뀔 때마다 더한 식이 조용히 어긋났다 — 궤도가 썸네일보다 아래에서 돌았다(2026-09-08 양자 제보).
        ElementFxOverlay(
            c.element,
            animated = fxOn,
            focusY = (portraitCenterRootY - heroTopRootY).coerceAtLeast(0f),
            modifier = Modifier.matchParentSize(),
        )

        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = glgDetailContentTop() + 12.dp, bottom = 24.dp)
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(if (scored) 148.dp else 120.dp)
                    .onGloballyPositioned { portraitCenterRootY = it.positionInRoot().y + it.size.height / 2f },
                contentAlignment = Alignment.Center,
            ) {
                // 점수 링 — 장당 평균이 캐릭터 최상 문턱에 얼마나 왔는지.
                if (scored) Canvas(Modifier.fillMaxSize()) {
                    val stroke = 6.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    val topLeft = Offset(inset, inset)
                    drawArc(
                        color = Color.White.copy(alpha = 0.7f),
                        startAngle = -90f, sweepAngle = 360f, useCenter = false,
                        topLeft = topLeft, size = arcSize, style = Stroke(width = stroke),
                    )
                    if (progress > 0f) {
                        drawArc(
                            color = RankTickOn,
                            startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                            topLeft = topLeft, size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                }
                // 초상 120 — 흰색 75% 바탕 · 등급 금테. 풀돌파는 안쪽으로 금 3 + 흰 2 가 등급 테를 대신한다(4성도 금, 12/1).
                Box(
                    Modifier
                        .size(120.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.75f))
                        .then(
                            if (full) Modifier.border(3.dp, Gold, CircleShape).padding(3.dp).border(2.dp, Color.White, CircleShape)
                            else Modifier.border(2.5.dp, rarityColor, CircleShape),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (c.iconUrl != null) {
                        AsyncImage(
                            model = c.iconUrl,
                            contentDescription = c.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(110.dp).clip(CircleShape),
                        )
                    } else {
                        GlgBadgeText(c.name.take(1), fontSize = 46.sp, color = ink)
                    }
                    // 풀돌파 빛 훑기 — 이미지 110 원 안에서 한 번(띠 폭 45% · -70% → 140%).
                    if (fullFx) Box(
                        Modifier.size(110.dp).clip(CircleShape).drawWithCache {
                            val bandW = size.width * 0.45f
                            val brush = shineBrush(bandW, 0.8f)
                            onDrawBehind {
                                val ms = fullFxMs.longValue
                                if (ms >= 0) drawShineBand(fullRankHeroSweep(ms), -0.7f, 1.4f, bandW, brush)
                            }
                        },
                    )
                }
                // 금빛 입자 — 초상 중심 기준. 시안은 초상 뒤(반투명 면 너머로 비침)지만 앱 초상은 불투명이라 위에 그린다.
                if (fullFx) Canvas(Modifier.matchParentSize()) {
                    val ms = fullFxMs.longValue
                    if (ms >= 0) drawFullRankMotes(ms)
                }
            }
            if (scored) {
                Text(
                    ArtifactScoring.heroScoreLabel(score, standing, game, keySet),
                    fontSize = 12.sp, color = HeroSubText, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            // 이름 — 줄 제한 없이 어절에서 접는다(Phrase 는 API 33+). 그림자는 걷었다.
            Text(
                c.name,
                fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary, textAlign = TextAlign.Center,
                style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading.copy(wordBreak = LineBreak.WordBreak.Phrase)),
                modifier = Modifier.padding(top = 12.dp),
            )
            // 메타 줄 — 원소 점 8 + 「물 · 5성 · Lv.90」, 오른쪽 6 에 뱃지 하나(넘치면 다음 줄).
            FlowRow(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                    if (c.element.isNotBlank()) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(base))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(heroMeta(game, c), fontSize = 12.sp, color = HeroSubText)
                }
                // 뱃지는 한 덩어리 — 자리가 없으면 둘이 함께 다음 줄로(iOS ViewThatFits 와 같은 구성, 12/1).
                if (badge != null || full) Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (badge != null) GldsBadge(badge, surface = Color.White)
                    if (full) GldsBadge(FULL_RANK_BADGE, tone = GldsBadgeTone.Gold, surface = FullRankHeroBadgeBg)
                }
            }
            RankTickBar(rankTicks(c.rank), 96.dp, Modifier.padding(top = 12.dp))
            Text(
                rankLine(game, c.rank), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                color = if (full) FullRankText else HeroSubText,
                fontWeight = if (full) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

/** 단계 줄 꺼짐(미개방 · 미발동) 원 면 · 글자(12/1 #A7B1AE → #6C727A). 원 글자는 면 위라 한 단 진하게(#6C727A 는 #F2F4F6 위 4.4). */
private val StepOffBg = Color(0xFFF2F4F6)
private val StepOffText = Color(0xFF6C727A)
private val StepOffNum = Color(0xFF4A5159)

/**
 * 단계 한 줄(11/30) — 번호 원 24(켜짐 #1A1C1E 바탕 흰 글자 / 꺼짐 #F2F4F6 바탕 #4A5159) · 이름 14 Bold · 설명 14 #4A5159(꺼짐 이름 · 설명 #6C727A, 12/1).
 * 돌파 탭(운명의 자리 · 성혼 · 형상 시네마)과 세트 효과가 같이 쓴다. 원은 [numLabel] 로 한 번만 읽힌다. iOS `stepRow` 와 같은 값.
 * [badge] 가 있으면 이름 오른쪽 6 에 GLDS 뱃지 Neutral(스타레일 장신구 세트, 11/30).
 */
@Composable
internal fun StepRow(num: String, on: Boolean, title: String, desc: String, numLabel: String, badge: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .offset(y = (-2).dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (on) TextPrimary else StepOffBg)
                .clearAndSetSemantics { contentDescription = numLabel },
            contentAlignment = Alignment.Center,
        ) {
            Text(num, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else StepOffNum)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) TextPrimary else StepOffText,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge != null) {
                    Spacer(Modifier.width(6.dp))
                    GldsBadge(badge)
                }
            }
            if (desc.isNotBlank()) {
                Text(
                    desc, fontSize = 14.sp, lineHeight = 20.sp, color = if (on) HeroSubText else StepOffText,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun EmptyEquipNote(text: String) {
    // 카드 없이 안내 한 줄(10/1) — 13 #6C727A.
    Text(text, fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 4.dp))
}

/**
 * 장비 탭 ① 무기 — 아이콘 타일 48(반경 12 · #F2F4F6) · 이름 15 Bold · 메타 「Lv.90 · 재련 5」 12 · 아래 16 에 값/라벨 칸.
 * 정련 효과는 스탯 칸(없으면 이름 줄) 아래 「특성 보기」(GLDS 버튼 XS Text, 12/1 — 보상 「N개 더 보기」와 같은 위 4 · 시작선)로
 * 바로 아래에 편다. 문장이 없으면 버튼도 없다.
 */
@Composable
internal fun EquipCard(w: EnkaWeapon, game: String, refinement: WeaponRefinement? = null) {
    // 장비 특성 — **출처가 둘이다.** 도감([NanokaApi])은 정련 단계별 정확한 문장을 주지만
    // 원신·스타레일만 지원하고 실패할 수 있다. 응답이 직접 준 설명([EnkaWeapon.traitDesc])은
    // 단계 구분이 없는 대신 **젠레스까지 있고 실패하지 않는다.** 도감을 우선하고 폴백한다.
    //
    // ⚠️ 응답 폴백은 **젠레스에서만** 쓴다. 원신·스타레일의 응답 설명(`desc`)은
    // 무기 소개문이라 특성이 아니다. 파싱에서 빼도 **캐시에 남은 값이 계속 떴던**
    // 전례가 있어, 읽는 쪽에서도 게임으로 한 번 더 막는다.
    val allowResponseTrait = game == "zzz"
    val traitName = refinement?.name?.ifBlank { null }
        ?: w.traitName.takeIf { allowResponseTrait }?.ifBlank { null }
    val traitDesc = refinement?.desc?.ifBlank { null }
        ?: w.traitDesc.takeIf { allowResponseTrait }?.ifBlank { null }
    var open by remember(w.id, w.name) { mutableStateOf(false) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(EquipTileBg),
                contentAlignment = Alignment.Center,
            ) {
                if (w.iconUrl != null) {
                    AsyncImage(
                        model = w.iconUrl, contentDescription = w.name, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                    )
                } else {
                    Text(w.name.take(1), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(w.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(weaponMeta(game, w), fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
        // 메인/서브 스탯 — 값 15 Bold 위 · 라벨 12 아래. 시안의 3칸 격자 자리에 둘을 앞에서부터 둔다.
        val cells = listOfNotNull(w.main, w.sub)
        if (cells.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.forEach { st ->
                    Column(Modifier.weight(1f)) {
                        Text(st.value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
                        Text(
                            st.label, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                repeat(3 - cells.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (traitDesc != null) {
            // 버튼 글자 시작선을 콘텐츠 시작선에 맞춘다 — 버튼 좌우 여백만큼 왼쪽으로 당긴다.
            // 터치 입력은 Compose 가 48dp 까지 넓힌다(최소 터치 타깃). TalkBack 포커스 경계와 레이아웃은 XS 28 그대로.
            GldsButton(
                if (open) "특성 접기" else "특성 보기", { open = !open },
                Modifier.padding(top = 4.dp).offset(x = -GldsSize.XS.padH),
                variant = GldsVariant.Text, size = GldsSize.XS,
            )
        }
        if (open && traitDesc != null) {
            Column(Modifier.padding(top = 4.dp)) {
                if (traitName != null) {
                    Text(traitName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(Modifier.height(4.dp))
                }
                Text(traitDesc, fontSize = 14.sp, color = HeroSubText, lineHeight = 20.sp)
            }
        }
    }
}

/**
 * 장비 탭 ② 성유물 — **인게임 장착 순서**로 한 줄에 한 장, 부옵까지 늘 편다.
 * 부위별 순위 · 점수 · 막대 · 굴림 눈금 · 메인 적합 체크 · 점선은 걷었다(11/30). 유효옵션은 부옵 글자 진하기로만 말한다.
 * 세트 효과 문장은 섹션 맨 아래.
 */
@Composable
internal fun ArtifactSection(c: EnkaChar, keySet: Set<StatTok>) {
    Column {
        c.artifacts.forEachIndexed { i, a ->
            if (i > 0) GldsHairline()
            ArtifactRow(a, keySet)
        }
        // 빈 keySet(젠레스 · 판정 불가)이면 부옵이 모두 같은 진하기라 범례도 없다.
        if (keySet.isNotEmpty()) {
            Text("진한 부옵 = 점수에 들어가는 유효 옵션", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
        }

        // 세트 효과 — 성유물의 일부다. 섹션 맨 아래, 돌파 탭과 같은 단계 줄(11/30): 원 = 세트 조각 수, 이름 = 세트, 설명 = 효과.
        // 강조색 개수 알약 · 종류 알약 · 작은 글자(10/11/12.5)는 걷었다.
        GldsHairline(Modifier.padding(top = if (keySet.isNotEmpty()) 12.dp else 0.dp))
        if (c.sets.isEmpty()) {
            Text("세트 효과 발동 없음", fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
        } else {
            // 효과 문장을 못 받은 세트도 빠지지 않는다 — 원(장착 수) + 세트 이름 줄만 그리고 문장은 생략한다.
            // 그때 발동 여부는 장착 수로 본다(2세트가 가장 작은 효과) — 11/30 확정.
            c.sets.flatMap { st -> if (st.effects.isEmpty()) listOf(st to null) else st.effects.map { st to it } }
                .forEachIndexed { i, (st, e) ->
                    if (i > 0) GldsHairline()
                    val pieces = e?.pieces ?: st.count
                    val on = e?.active ?: (st.count >= 2)
                    StepRow(
                        num = "$pieces", on = on, title = st.name, desc = e?.text.orEmpty(),
                        numLabel = if (on) "${pieces}세트" else "${pieces}세트 미발동",
                        badge = setKindBadge(st),
                    )
                }
        }
    }
}

/** 세트 묶음 사이 진한 선 — 게임 일정 「일정 사이」 선과 같은 값. */
private val SetGroupHair = Color(0xFFD8D8DE)

/**
 * 장비 탭 ② 성유물 — **세트별 묶음**(12/1). [artifactSetGroups] 가 정한 순서대로, 못 묶으면 호출부가 [ArtifactSection] 을 그린다.
 * 묶음 = 세트 머리 → 8 → 효과 줄(줄 사이 8, 헤어라인 없음) → 12 → 헤어라인 → 그 세트 유물 줄(줄 사이 헤어라인).
 * 묶음 사이는 진한 선 1 #D8D8DE + 다음 머리 위 16. 범례는 마지막 묶음 아래 12. iOS `artifactGroupSection` 과 같은 값.
 */
@Composable
internal fun ArtifactGroupSection(groups: List<ArtifactSetGroup>, keySet: Set<StatTok>) {
    Column {
        groups.forEachIndexed { gi, g ->
            if (gi > 0) Box(Modifier.padding(bottom = 16.dp).fillMaxWidth().height(1.dp).background(SetGroupHair))
            SetGroupHead(g)
            if (g.effects.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    g.effects.forEach { SetEffectRow(it) }
                }
            }
            GldsHairline(Modifier.padding(top = 12.dp))
            g.artifacts.forEachIndexed { i, a ->
                if (i > 0) GldsHairline()
                ArtifactRow(a, keySet)
            }
        }
        // 빈 keySet(젠레스 · 판정 불가)이면 부옵이 모두 같은 진하기라 범례도 없다.
        if (keySet.isNotEmpty()) {
            Text("진한 부옵 = 점수에 들어가는 유효 옵션", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

/** 세트 머리 — 이름 15 Bold(줄 제한 없음 · 어절 접힘, Phrase 는 API 33+) + 장신구 뱃지 6 · 오른쪽 「N개 장착」 12, 이름 첫 줄 기준선. */
@Composable
private fun SetGroupHead(g: ArtifactSetGroup) {
    Row(Modifier.fillMaxWidth()) {
        Row(Modifier.weight(1f).alignByBaseline()) {
            Text(
                g.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
                style = LocalTextStyle.current.copy(lineBreak = LineBreak.Simple.copy(wordBreak = LineBreak.WordBreak.Phrase)),
                modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
            )
            g.badge?.let {
                Spacer(Modifier.width(6.dp))
                GldsBadge(it, Modifier.alignByBaseline())
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(setCountLabel(g), fontSize = 12.sp, color = TextSecondary, maxLines = 1, modifier = Modifier.alignByBaseline())
    }
}

/** 효과 줄 — 왼쪽 40 에 「2세트」 14 Bold → 12 → 문장 14 #4A5159 행 20(유물 줄 글자 시작선 52). 미발동은 둘 다 #6C727A(12/1). 한 번에 읽힌다. */
@Composable
private fun SetEffectRow(e: EnkaSetEffect) {
    val on = e.active
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = setEffectA11y(e) },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            setEffectLabel(e), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
            color = if (on) TextPrimary else StepOffText, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
            modifier = Modifier.width(40.dp),
        )
        Text(setEffectText(e), fontSize = 14.sp, lineHeight = 20.sp, color = if (on) HeroSubText else StepOffText, modifier = Modifier.weight(1f))
    }
}

/** 성유물 한 줄 — 타일 40(반경 10 · #F2F4F6) · 부위 12 · 메인 「HP 4,780」 15 Bold · 오른쪽 「+20」 12 · 부옵 2열 14. iOS `artifactRow` 와 같은 값. */
@Composable
private fun ArtifactRow(a: EnkaArtifact, keySet: Set<StatTok>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(EquipTileBg),
            contentAlignment = Alignment.Center,
        ) {
            if (a.iconUrl != null) {
                AsyncImage(
                    model = a.iconUrl, contentDescription = a.slot, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                )
            } else {
                Text(a.slot.take(1), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(a.slot, fontSize = 12.sp, color = TextSecondary)
            Row(Modifier.padding(top = 2.dp)) {
                Text(
                    "${a.main.label} ${a.main.value}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
                Spacer(Modifier.width(6.dp))
                Text("+${a.level}", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.alignByBaseline())
            }
            if (a.subs.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    a.subs.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { sub -> SubStatCell(sub, keySet, Modifier.weight(1f)) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 부옵 한 칸 — 라벨 왼쪽 · 값 오른쪽, 14. 유효면 #1A1C1E SemiBold, 아니면 #A7B1AE.
 * 판정은 점수 산식과 **같은 함수**([ArtifactScoring.isEffective]) — 진한 부옵 = 점수에 들어간 부옵.
 * 빈 [keySet] 이면 판정이 없어 전부 #1A1C1E Regular.
 */
@Composable
private fun SubStatCell(s: EnkaStatLine, keySet: Set<StatTok>, modifier: Modifier = Modifier) {
    val judged = keySet.isNotEmpty()
    val key = judged && ArtifactScoring.isEffective(keySet, s.label)
    val color = if (!judged || key) TextPrimary else SubDimText
    val weight = if (key) FontWeight.SemiBold else FontWeight.Normal
    Row(modifier) {
        Text(
            s.label, fontSize = 14.sp, fontWeight = weight, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        Text(s.value, fontSize = 14.sp, fontWeight = weight, color = color, maxLines = 1)
    }
}
