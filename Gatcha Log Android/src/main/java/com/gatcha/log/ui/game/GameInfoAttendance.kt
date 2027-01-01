package com.gatcha.log.ui.game

import com.gatcha.log.ui.theme.LocalAccentDeep
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.data.AttendanceDayLevel
import com.gatcha.log.data.AttendanceGameStat
import com.gatcha.log.data.AttendanceLogic
import com.gatcha.log.data.AttendanceSummary
import com.gatcha.log.data.DailyGameSummary
import com.gatcha.log.data.DailyGameTasks
import com.gatcha.log.data.DailyHeadline
import com.gatcha.log.data.DailyLogic
import com.gatcha.log.data.DailyTask
import com.gatcha.log.data.DateUtil
import com.gatcha.log.data.GameVersionLine
import com.gatcha.log.data.GameVersions
import com.gatcha.log.data.HoyoCalendar
import com.gatcha.log.data.Game
import com.gatcha.log.data.HoyoLinkAlert
import com.gatcha.log.data.HoyolabConfig
import com.gatcha.log.ui.home.HoyoLinkBanner
import com.gatcha.log.data.LiveNote
import com.gatcha.log.data.NoteStat
import com.gatcha.log.data.TaskStats
import com.gatcha.log.ui.components.GameTagSize
import com.gatcha.log.ui.components.GlgGameTag
import com.gatcha.log.ui.components.SkeletonBox
import com.gatcha.log.ui.components.GlgTabHeaderHeight
import com.gatcha.log.ui.components.GlgLineIcons
import com.gatcha.log.ui.components.GldsButton
import com.gatcha.log.ui.components.GldsSize
import com.gatcha.log.ui.components.GldsVariant
import com.gatcha.log.ui.theme.*

// ============================================================ 데일리 히어로 2.0
/**
 * 게임 정보 탭 최상단 지면.
 *
 * ## 왜 히어로인가
 *
 * 1.0 은 "지금 상태가 어떤가"에 답했다 — 게임 셋의 행동력·출석을 같은 무게로 늘어놓고,
 * 무엇부터 할지는 사용자가 세 줄을 읽고 판단하게 했다. 2.0 은 **판단을 앞으로 당긴다.**
 * 가장 급한 하나가 지면을 지배하고(지출 상세 히어로와 같은 결), 나머지는 아래로 내려간다.
 *
 * 급한 게 없으면 히어로 대신 조용한 요약을 쓴다([DailyLogic.hero] 가 null). 안 급한 일을
 * 크게 띄우면 다음에 진짜 급할 때 그 자리가 안 읽힌다.
 *
 * 판단 규칙은 전부 [DailyLogic] 에 있다 — 여기는 그리기만 한다.
 *
 * @param topInset 상태바 높이. 히어로 배경이 상태바까지 이어지고 글자는 그 아래에서 시작한다.
 */
@Composable
internal fun DailyHeroSection(
    topInset: Dp,
    /** 연동 만료 배너 — 히어로 위에 선다. 없으면 null. */
    linkAlert: HoyoLinkAlert? = null,
    notes: List<LiveNote>,
    /** 게임별 노트 실패 사유 — 노트가 비었을 때 "노트 없음" 대신 보여준다. */
    noteErrors: Map<String, String> = emptyMap(),
    attendanceToday: Set<String>,
    attendanceHistory: Map<String, Set<String>>,
    hoyolab: HoyolabConfig,
    checkingIn: String?,
    streak: Int,
    /** 출석을 세는 게임([SpendingViewModel.trackedAttendanceGames]) — UID 없는 게임은 할 일·분모에서 뺀다. */
    attendanceGames: List<Game>,
    /** 숙제 완주율 — 게임 줄 우측에 함께 보여준다(별도 섹션 폐기). */
    taskStats: List<TaskStats>,
    /** 지금 돌고 있는 게임 버전 — 타일 아래 한 줄. 비면 줄 자체를 안 그린다. */
    gameVersions: List<GameVersionLine> = emptyList(),
    /** 그 값을 처음 받아오는 중인가 — 그동안 같은 자리에 스켈레톤을 세운다. */
    gameVersionsLoading: Boolean = false,
    onCheckIn: (String) -> Unit,
    onCheckInAll: () -> Unit,
    onConfigClick: () -> Unit,
    /** 출석 상세로 — 기록·달력은 매일 볼 게 아니라 페이지로 뺐다. */
    onOpenAttendance: () -> Unit = {},
    /** 전투 진행도·수입 일지 상세로 — 데일리와 같은 '오늘 뭐 했나' 맥락이라 여기서 들어간다. */
    onOpenGameContent: (() -> Unit)? = null,
    /** 엔드콘텐츠로 — 위 카드의 두 번째 줄. null 이면 줄 자체가 안 뜬다. */
    onOpenClears: (() -> Unit)? = null,
    /** HoYoLAB 뽑기 기록으로 — 스타레일 · 젠레스 UID 가 있을 때만 넘어온다. null 이면 칸이 없다. */
    onOpenHoyoGacha: (() -> Unit)? = null,
) {
    // 헤더(버튼 줄)가 히어로 위에 겹친다 — 그만큼 아래에서 시작한다.
    val headTop = topInset + GlgTabHeaderHeight

    if (!hoyolab.isLinked) {
        LinkPrompt(headTop, onConfigClick)
        return
    }

    val tasks = remember(notes, attendanceToday, attendanceGames) {
        DailyLogic.tasks(notes, attendanceToday, games = attendanceGames)
    }
    val headline = remember(tasks) { DailyLogic.headline(tasks) }
    // 행동력은 위 카드가 전담한다 — 목록에는 일일·주간·출석만, 그것도 게임당 한 줄로 묶는다.
    val grouped = remember(tasks, taskStats) { DailyLogic.byGame(tasks, taskStats) }
    // 행동력 카드는 3게임을 나란히 놓고 비교하는 게 쓸모다 — 게임을 골라 좁히지 않는다.
    val summaries = remember(notes, attendanceToday, tasks) { DailyLogic.summaries(notes, attendanceToday, tasks) }
    val attendance = remember(attendanceHistory, attendanceToday, streak, attendanceGames) {
        AttendanceLogic.summary(attendanceHistory, attendanceToday, streak, games = attendanceGames)
    }

    Column {
        if (linkAlert != null) {
            Spacer(Modifier.height(headTop))
            HoyoLinkBanner(linkAlert, onConfigClick)
        }
        DailyHeadlineHero(headline, if (linkAlert != null) 8.dp else headTop, streak)

        Column {
            // 행동력 · 오늘 할 일 · 바로가기를 **한 덩어리**에 담는다(2026-09-28 지시). 셋 다 "오늘 뭘 하나" 라
            // 같은 덩어리인데, 카드 셋으로 갈라져 있어 세로로 세 번 끊겨 읽혔다. 사이는 구분선으로 가른다.
            // 카드는 걷었다(10/1) — 화면 폭 섹션(좌우 20)으로 두고 아래 버전 줄과는 띠로 가른다.
            run {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp)) {
                    ResinSection(summaries, noteErrors)
                    if (grouped.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = DividerColor)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "오늘 할 일",
                            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        grouped.forEachIndexed { i, g ->
                            if (i > 0) HorizontalDivider(color = DividerColor)
                            GameTaskRow(g, inProgress = checkingIn == g.gameKey, enabled = checkingIn == null) { onCheckIn(g.gameKey) }
                        }
                    }
                    // 출석 · 전투 진행도 · 엔드콘텐츠 · 뽑기 기록 — 들어가서 보는 기록이라 **퀵버튼**으로 둔다.
                    // 출석 실행은 위 게임별 줄과 상세에서.
                    Spacer(Modifier.height(12.dp))
                    DailyQuickButtons(
                        attendance = attendance,
                        onOpenAttendance = onOpenAttendance,
                        onOpenGameContent = onOpenGameContent,
                        onOpenClears = onOpenClears,
                        onOpenHoyoGacha = onOpenHoyoGacha,
                    )
                }
            }
            // 값이 오면 카드가 **없다가 생기는** 대신 스켈레톤이 내용으로 바뀐다. 예전엔 로딩이
            // 끝나는 순간 카드 한 장이 통째로 끼어들어 아래 목록이 밀려 내려갔다(2026-09-17 제보).
            // 실패해서 끝내 비면 그때는 줄 자체를 안 그린다 — 없는 값을 빈 카드로 세우지 않는다.
            if (gameVersions.isNotEmpty()) {
                GiBand()
                GameVersionStrip(gameVersions)
            } else if (gameVersionsLoading) {
                GiBand()
                GameVersionStripSkeleton()
            }
        }
    }
}

/**
 * 히어로 — **색면도 없고, 게임에도 치우치지 않는다.**
 *
 * 색면: 지출 상세 히어로가 게임색 파스텔을 상태바까지 깔아 지면을 지배하는데, 데일리까지
 * 같은 판을 쓰면 두 화면이 구분되지 않는다. 여기는 글자와 여백만으로 세운다.
 *
 * 게임 중립: 예전엔 가장 급한 한 건(주로 원신 레진)을 크게 올렸다. 데일리는 3게임을 함께
 * 관리하는 화면이라 한 게임이 제목을 차지하면 편향돼 보인다 — 히어로는 "오늘 전체"만
 * 말하고, 어느 게임의 무엇인지는 아래 목록이 맡는다.
 */
@Composable
private fun DailyHeadlineHero(h: DailyHeadline, headTop: Dp, streak: Int) {
    val accent = LocalAccent.current
    val mark = if (h.urgent) DangerText else accent
    HeroFrame(headTop) {
        HeroKicker("오늘의 데일리", mark, streak)
        Spacer(Modifier.height(12.dp))
        Text(
            h.title,
            fontSize = 27.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
            letterSpacing = (-0.7).sp,
        )
        if (h.subtitle.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(h.subtitle, fontSize = 13.sp, color = TextSecondary)
        }
    }
}

/** 히어로 공통 틀 — 배경 없음. 헤더(툴바) 아래에서 시작하고 좌우는 섹션과 같은 16dp. */
@Composable
private fun HeroFrame(headTop: Dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .padding(top = headTop, bottom = 22.dp)
            .padding(horizontal = 16.dp),
        content = content,
    )
}

/** 히어로 첫 줄 — 짧은 색 막대 + 무엇에 대한 이야기인가 + 연속 기록. */
@Composable
private fun HeroKicker(title: String, color: Color, streak: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(18.dp).height(3.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = color)
        Spacer(Modifier.weight(1f))
        if (streak > 0) {
            Text("연속 ${streak}일", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
        }
    }
}

/** 미연동 안내 — 좌측 정렬(중앙정렬 4단 스택은 빈 상태의 기본 슬롭이다). */
@Composable
private fun LinkPrompt(headTop: Dp, onConfigClick: () -> Unit) {
    val accent = LocalAccent.current
    HeroFrame(headTop) {
        HeroKicker("오늘의 데일리", accent, 0)
        Spacer(Modifier.height(12.dp))
        Text("HoYoLAB 을 연동해 주세요", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "연동하면 행동력·일일 숙제·출석을 한곳에서 볼 수 있어요.",
            fontSize = 13.sp, color = TextSecondary,
        )
        Spacer(Modifier.height(16.dp))
        GldsButton("연동하기", onClick = onConfigClick)
    }
}

/**
 * 행동력 — 3게임을 **나란히**(데일리 카드의 첫 덩어리).
 *
 * 세로로 3행 쌓으면 여전히 세 덩어리로 읽힌다. 가로로 나란히 두면 눈이 한 번에 훑고
 * 어느 게임이 차 있는지 비교된다 — 게임 수가 셋으로 고정이라 폭이 흔들리지 않는다.
 */
@Composable
private fun ResinSection(items: List<DailyGameSummary>, noteErrors: Map<String, String>) {
    val allFull = remember(items) { DailyLogic.allResinFull(items) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 카드 안 덩어리 제목 — 행동력 · 오늘 할 일은 한 카드에 합쳐졌으므로 제목이 **덩어리를 가른다.**
            // 회색 12 로는 본문에 묻혀(2026-09-28 지적) 진한 14 로 세운다.
            Text("행동력", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            if (allFull) {
                Spacer(Modifier.width(7.dp))
                AlarmBell()
                Spacer(Modifier.width(5.dp))
                Text("모두 가득", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DangerText)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { s -> ResinCell(s, noteErrors[s.gameKey], Modifier.weight(1f)) }
        }
    }
}

/**
 * 3게임 모두 행동력이 가득일 때만 뜨는 비상벨 — 흔들고 쉬고를 반복한다.
 *
 * 계속 떠는 대신 **울림 0.6초 + 정지 1.8초** 로 끊는 건, 상시 진동이 시선을 붙잡아
 * 정작 아래 숫자를 못 읽게 만들기 때문이다. 이 상태 자체가 드물어서(세 게임 다 가득)
 * 애니메이션이 늘 돌지도 않는다.
 */
@Composable
private fun AlarmBell() {
    val transition = rememberInfiniteTransition(label = "resinBell")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2400
                0f at 0
                -15f at 70
                15f at 150
                -12f at 230
                12f at 310
                -7f at 390
                7f at 470
                0f at 560
                0f at 2400   // 나머지는 정지
            },
        ),
        label = "resinBellAngle",
    )
    Icon(
        Icons.Default.NotificationsActive,
        contentDescription = "3게임 모두 행동력이 가득 찼어요",
        tint = DangerText,
        modifier = Modifier
            .size(16.dp)
            .graphicsLayer {
                rotationZ = angle
                transformOrigin = TransformOrigin(0.5f, 0.15f) // 종을 매단 지점을 축으로
            },
    )
}

/** 행동력 한 칸 — 게임 약칭 · 현재/최대 · 게이지 · 언제 가득. */
@Composable
private fun ResinCell(s: DailyGameSummary, error: String?, modifier: Modifier = Modifier) {
    val color = s.colorArgb.toColor()
    Column(modifier) {
        // 게임명 옆에 **그 게임의 인게임 명칭**을 붙인다. 셋 다 세는 것이 다른 재화인데
        // 숫자만 나란히 두면 같은 단위처럼 읽힌다 — 레진 160 과 배터리 240 은 다른 자원이다.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.gameShort, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(
                s.resinLabel, fontSize = 9.5.sp, fontWeight = FontWeight.Medium,
                color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        if (s.hasNote) {
            Text(
                s.resinValue,
                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = if (s.resinFull) DangerText else TextPrimary, maxLines = 1,
            )
            Spacer(Modifier.height(7.dp))
            LinearProgressIndicator(
                progress = { s.resinRatio },
                color = if (s.resinFull) DangerText else color,
                trackColor = ProgressEmpty,
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (s.resinFull) "가득" else s.resinRecovery.ifBlank { "—" },
                fontSize = 10.5.sp, color = TextSecondary, maxLines = 1,
            )
        } else {
            Text("—", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(Modifier.height(7.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(ProgressEmpty))
            Spacer(Modifier.height(6.dp))
            // 실패 사유가 있으면(비공개 전적 등) 그걸 보여준다 — 칸이 좁아 두 줄까지만.
            Text(
                error ?: "노트 없음", fontSize = 10.5.sp, color = TextSecondary,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


/**
 * 게임 하나의 남은 할 일 — 한 줄.
 *
 * 낱개로 늘어놓으면 3게임 × 최대 4종이라 목록이 금세 열 줄을 넘는다. 게임당 한 줄로
 * 묶으면 세 줄로 끝나고, 어느 게임에 뭐가 남았는지가 한눈에 들어온다.
 */
@Composable
// enabled — 다른 게임이 출석 중이어도 막는다. 스피너는 그 게임 줄에만 뜨므로 나머지 버튼이 눌려
// 보이는데, 눌러도 VM 이 무시해 아무 반응이 없었다.
private fun GameTaskRow(g: DailyGameTasks, inProgress: Boolean, enabled: Boolean, onCheckIn: () -> Unit) {
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(16.dp).clip(CircleShape).background(g.colorArgb.toColor()))
        Spacer(Modifier.width(10.dp))
        Text(g.gameShort, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.width(10.dp))
        Text(
            g.summary, fontSize = 12.5.sp, color = TextSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        // 완주율 — 기록이 없으면(-1) 아예 안 쓴다. 근거 없는 퍼센트를 띄우지 않는다.
        if (g.rate >= 0) {
            Spacer(Modifier.width(8.dp))
            Text("${g.rate}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
        }
        if (g.canCheckIn) {
            Spacer(Modifier.width(8.dp))
            if (inProgress) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
            } else {
                GldsButton("출석", onClick = onCheckIn, variant = GldsVariant.Secondary, size = GldsSize.XS, enabled = enabled)
            }
        }
    }
}

/**
 * 출석 · 전투 진행도 · 엔드콘텐츠 · 뽑기 기록 — 한 줄 최대 4칸.
 *
 * 넷 다 "들어가서 보는 기록"이라 성격이 같다. 예전엔 출석이 접히는 카드, 나머지 둘이
 * 두 줄짜리 카드로 갈라져 있어 같은 부류가 세로로 세 덩어리를 잡아먹었다.
 *
 * 타일 안에 다시 버튼을 넣으므로 **탭 영역을 겹치지 않게** 나눈다 — 진입은 위쪽 본문,
 * 출석은 아래 버튼. 하나의 클릭 영역 안에 다른 클릭 영역을 겹쳐 두면 어느 쪽이 먹었는지
 * 눈으로 구분되지 않는다.
 */
@Composable
private fun DailyQuickButtons(
    attendance: AttendanceSummary,
    onOpenAttendance: () -> Unit,
    onOpenGameContent: (() -> Unit)?,
    onOpenClears: (() -> Unit)?,
    onOpenHoyoGacha: (() -> Unit)?,
) {
    // E안(9/30, 캔버스 「데일리 퀵버튼 시안」) — 칸(2~4)을 옅은 강조색 띠 하나로 묶는다. 할 일이 남은 출석만
    // 흰 칸으로 떠오르고 빨간 개수 배지. 늘 세로형(아이콘 위 · 글자 아래)이라 좁은 폰에서도 말줄임이 없다.
    // 호요랜드 바로가기(회색 칸 4개)와 모양이 갈려 어느 카드 소속인지 섞이지 않는다.
    val accent = LocalAccent.current
    val pending = !attendance.allDone
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.08f)).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DailyQuickButton(
            GlgLineIcons.Attendance, "출석 체크", Modifier.weight(1f),
            raised = pending, badge = if (pending) attendance.pending else 0, onClick = onOpenAttendance,
        )
        if (onOpenGameContent != null) {
            if (!pending) DailyQuickDivider()
            DailyQuickButton(GlgLineIcons.Progress, "전투 진행도", Modifier.weight(1f), onClick = onOpenGameContent)
        }
        if (onOpenClears != null) {
            if (onOpenGameContent != null || !pending) DailyQuickDivider()
            DailyQuickButton(GlgLineIcons.Party, "엔드콘텐츠", Modifier.weight(1f), onClick = onOpenClears)
        }
        if (onOpenHoyoGacha != null) {
            if (onOpenClears != null || onOpenGameContent != null || !pending) DailyQuickDivider()
            DailyQuickButton(GlgLineIcons.GachaHistory, "뽑기 기록", Modifier.weight(1f), onClick = onOpenHoyoGacha)
        }
    }
}

/**
 * 지금 돌고 있는 게임 버전 — 데일리 타일 아래 카드 한 장.
 *
 * 확인 대상은 **숫자**다. 게임명과 한 줄에 같은 크기로 놓으면 먼저 읽히지 않아,
 * 게임명은 작게 내리고 버전만 키워 위아래로 쌓았다. 세 칸을 같은 폭으로 갈라
 * 게임끼리 훑어 비교되게 한다.
 *
 * 예전엔 **면 없이 맨 행**으로 뒀다 — 위 타일이 매일 누르는 것이고 이건 참조용이라는
 * 관계를 여백만으로 표현하려던 것이었는데, 카드들 사이에 낀 맨 글자가 소속 없이
 * 떠 보였다. 이 섹션의 다른 덩어리(오늘 할 일·타일)와 같은 카드로 맞춘다.
 *
 * 게임색은 **글자가 아니라 막대**가 진다. 게임색을 작은 글자에 입히면 젠레스(주황
 * `F5A623`, 흰 배경 대비 2.1:1)·원신(3.0:1)이 읽히지 않는다. 막대는 글자가 아니라
 * 표식이라 옅어도 되고, 색면이 두 줄 높이로 서니 점보다 알아보기도 쉽다. 그러면서
 * 칸을 가르는 일까지 겸해 구분선을 따로 그을 필요가 없어진다.
 */
@Composable
private fun GameVersionStrip(versions: List<GameVersionLine>) {
    run {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
            Text("현재 버전", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                versions.forEach { v ->
                    Row(Modifier.weight(1f)) {
                        Box(
                            Modifier.width(3.dp).fillMaxHeight()
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(v.colorArgb.toColor())
                        )
                        Spacer(Modifier.width(7.dp))
                        // 칸 안에서는 **가운데** — 칸 폭이 균등하므로 좌측정렬로 두면 글자 길이가
                        // 제각각인 만큼 칸마다 시작점만 같고 덩어리가 왼쪽으로 쏠려 보인다.
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                v.gameShort,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                v.version,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 현재 버전 스켈레톤 — [GameVersionStrip] 과 **같은 카드 · 같은 높이**.
 *
 * "현재 버전" 라벨은 스켈레톤으로 덮지 않는다. 글자가 고정이라 가릴 이유가 없고, 카드가
 * 무엇인지 먼저 읽히면 채워지는 것이 무엇인지도 같이 읽힌다.
 */
@Composable
private fun GameVersionStripSkeleton() {
    run {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
            Text("현재 버전", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // 칸 수는 데이터 쪽이 안다([GameVersions.trackedCount]) — 여기에 숫자를 박으면
                // 게임이 늘 때 스켈레톤만 옛 칸 수로 남는다.
                repeat(GameVersions.trackedCount) {
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // 게임명(10.5sp) · 버전(16sp) 두 줄과 같은 높이로 맞춘다.
                        // 다섯 칸이 한 줄에 서므로 칸 폭(약 58dp)을 넘지 않게 잡는다.
                        SkeletonBox(Modifier.fillMaxWidth(0.8f).height(13.dp))
                        Spacer(Modifier.height(5.dp))
                        SkeletonBox(Modifier.fillMaxWidth(0.6f).height(17.dp))
                    }
                }
            }
        }
    }
}

/**
 * 퀵버튼 한 칸 — 아이콘 옆에 제목 · 상태를 두는 **가로형**, 흰 면 + 얇은 테두리.
 *
 * 호요랜드 카드의 바로가기 칸(회색 면 · 세로형)과 **일부러 다르게** 간다(2026-09-28 지시) — 같은 탭에
 * 같은 모양이 두 번 나오면 어느 카드 소속인지 흐려진다. iOS `DailyQuickButton` 과 같은 값.
 */
@Composable
private fun DailyQuickButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    /** 흰 칸으로 띄운다 — 할 일이 남은 칸(출석 미완료). 아이콘은 위험색. */
    raised: Boolean = false,
    /** 오른쪽 위 빨간 개수 배지(0 이면 없음). */
    badge: Int = 0,
    onClick: () -> Unit,
) {
    val deep = LocalAccentDeep.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.fillMaxHeight()
            .then(if (raised) Modifier.shadow(1.dp, shape, ambientColor = Color(0x14000000), spotColor = Color(0x14000000)) else Modifier)
            .clip(shape).background(if (raised) Color.White else Color.Transparent)
            .clickable { onClick() }.padding(vertical = 10.dp, horizontal = 2.dp),
    ) {
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, null, tint = if (raised) DangerText else deep, modifier = Modifier.size(20.dp))
            // 4칸이라 좁으면 어절(공백)에서만 두 줄로 접는다(11/30) — 줄이거나 말줄임하지 않는다. Phrase 는 API 33+ 만, 미만은 기본 줄바꿈.
            Text(
                title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (raised) TextPrimary else deep,
                maxLines = 2, textAlign = TextAlign.Center,
                style = LocalTextStyle.current.copy(lineBreak = LineBreak.Simple.copy(wordBreak = LineBreak.WordBreak.Phrase)),
            )
        }
        if (badge > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = (-4).dp).heightIn(min = 18.dp).widthIn(min = 18.dp)
                    .clip(CircleShape).background(DangerText).padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$badge", fontSize = 10.5.sp, fontWeight = FontWeight.Black, color = Color.White) }
        }
    }
}

/** 띠 안 칸 사이 세로 선 — 흰 칸 옆에는 두지 않는다. */
@Composable
private fun DailyQuickDivider() {
    Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 12.dp).background(LocalAccent.current.copy(alpha = 0.2f)))
}

// ============================================================ 출석 상세 페이지
/**
 * 출석 체크 상세 — 오늘 상태 · 게임별 · 최근 7일 · 월 달력.
 *
 * 예전엔 데일리의 접히는 카드 안에 7일 스트립과 달력만 있었다. 그 안에서 할 수 있는 건
 * '전체 출석' 하나뿐이라, 한 게임만 빠졌을 때도 세 게임을 통째로 다시 돌려야 했다.
 * 페이지로 꺼내면서 **게임별 줄에 각자 버튼**을 달고, 이번 달 누계를 함께 보여준다.
 */
@Composable
internal fun AttendanceDetailContent(
    summary: AttendanceSummary,
    history: Map<String, Set<String>>,
    /** 출석을 세는 게임([summary] 를 만든 것과 같은 목록) — 7일 스트립 · 달력의 「전체 출석」 판정에 쓴다. */
    games: List<Game>,
    checkingIn: String?,
    onCheckIn: (String) -> Unit,
    onCheckInAll: () -> Unit,
) {
    // 카드 셋을 걷고 섹션 셋으로(10/1) — 오늘 · 게임별 · 최근 7일, 사이는 GiBand. 달력 판·통계 칸은 내용 묶음이라 둔다.
    Column(Modifier.fillMaxWidth()) {
        AttendanceTodayCard(summary, checkingIn, onCheckInAll)
        GiBand()
        // 마지막 줄이 위아래 12 를 가져 섹션 아래는 8 — 띠까지 눈에 20(10/1).
        GiPageSection("게임별 출석", bottom = 8.dp) {
            summary.games.forEachIndexed { i, g ->
                if (i > 0) GiHairline()
                AttendanceGameRow(g, summary.monthElapsedDays, inProgress = checkingIn == g.gameKey, enabled = checkingIn == null) {
                    onCheckIn(g.gameKey)
                }
            }
        }
        GiBand()
        GiPageSection("최근 7일") {
            WeekAttendanceStrip(history, games)
            Spacer(Modifier.height(16.dp))
            MonthAttendanceCalendar(history, games)
        }
    }
}

/** 오늘 요약 — 진행 링 대신 큰 숫자 + 연속·이번 달. */
@Composable
private fun AttendanceTodayCard(summary: AttendanceSummary, checkingIn: String?, onCheckInAll: () -> Unit) {
    val accent = LocalAccent.current
    val mark = if (summary.allDone) accent else DangerText
    // 카드 면을 걷고 섹션으로(10/1). '오늘' 은 12 회색 라벨 → 17 섹션 제목.
    GiPageSection("오늘") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${summary.todayDone}", fontSize = 34.sp, fontWeight = FontWeight.Bold,
                color = mark, letterSpacing = (-1).sp,
            )
            Text(
                " / ${summary.todayTotal} 게임", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = TextSecondary, modifier = Modifier.padding(bottom = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            if (!summary.allDone) {
                GldsButton("전체 출석", onClick = onCheckInAll, size = GldsSize.S, loading = checkingIn != null)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AttendanceStat("연속 기록", if (summary.streak > 0) "${summary.streak}일" else "—", Modifier.weight(1f))
            AttendanceStat(
                "이번 달 전체 출석",
                "${summary.monthFullDays}일 / ${summary.monthElapsedDays}일",
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AttendanceStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = Color(0xFFF7F8FA), shape = RoundedCornerShape(12.dp), modifier = modifier) {
        // 라벨 10.5 → 12.5 · 값 13.5 → 15(10/1) — 가독성.
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, fontSize = 12.5.sp, color = TextSecondary, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
        }
    }
}

/** 게임 한 줄 — 오늘 상태 + 이번 달 누계, 안 했으면 그 자리에서 출석. */
@Composable
// enabled — [GameTaskRow] 와 같은 이유로 어느 게임이든 출석 중이면 막는다.
private fun AttendanceGameRow(g: AttendanceGameStat, elapsed: Int, inProgress: Boolean, enabled: Boolean, onCheckIn: () -> Unit) {
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(20.dp).clip(CircleShape).background(g.colorArgb.toColor()))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            // 게임명 13 → 15 · 누계 11 → 13(10/1).
            Text(g.gameShort, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                "이번 달 ${g.monthCount}일" + if (elapsed > 0) " / ${elapsed}일" else "",
                fontSize = 13.sp, color = TextSecondary,
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            inProgress -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
            g.checkedToday -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, "완료", tint = accent, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("완료", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
            }
            else -> GldsButton("출석", onClick = onCheckIn, variant = GldsVariant.Secondary, size = GldsSize.XS, enabled = enabled)
        }
    }
}

// 게임 선택(Segmented) 전용 지면은 없앴다 — 전체/선택 두 갈래로 레이아웃이 갈려 있어
// 한쪽만 고치는 실수가 반복됐다. 이제 필터는 목록을 줄일 뿐 지면 구조를 바꾸지 않는다.

// 출석 완료도(없음 · 일부 · 전체)는 공용 [AttendanceLogic.dayLevel] 이 가른다(27.52.0) — 이번 달 누계 · 마이페이지와 같은 판정.
// 예전엔 여기서 "그날 출석한 게임 **수**가 세는 게임 수 이상인가"로 따로 판정해서, 세는 게임이 바뀐 사용자의
// 지난 날짜가 달력에서는 '전체', 같은 화면의 누계에서는 '일부'로 갈렸다.
// games 는 출석을 세는 게임 — 안 하는 게임까지 넣으면 다 한 날도 '일부'로 칠해진다.

private fun dowKo(cal: java.util.Calendar): String =
    arrayOf("일", "월", "화", "수", "목", "금", "토")[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1]

/** 최근 7일 출석 스트립 (오늘 = 맨 오른쪽). */
@Composable
private fun WeekAttendanceStrip(history: Map<String, Set<String>>, games: List<Game>) {
    val accent = LocalAccent.current
    val days = remember(history) {
        (6 downTo 0).map { offset ->
            val cal = HoyoCalendar.instance().apply { add(java.util.Calendar.DAY_OF_YEAR, -offset) }
            Triple(cal.get(java.util.Calendar.DAY_OF_MONTH), dowKo(cal), history[DateUtil.hoyoDayKey(cal.timeInMillis)].orEmpty())
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        days.forEachIndexed { i, (dayNum, dow, done) ->
            val isToday = i == 6
            val level = AttendanceLogic.dayLevel(done, games)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(dow, fontSize = 12.sp, color = if (isToday) accent else TextSecondary, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                Spacer(Modifier.height(5.dp))
                // 날짜는 **항상** 보여준다 — 예전엔 전체 출석한 날을 체크 아이콘으로 덮어버려
                // 정작 며칠인지 알 수 없었다. 완료 표시는 채움색 + 우상단 작은 체크로 한다.
                //
                // 배지는 원 **바깥** Box 에 올린다 — 원에 clip(CircleShape) 이 걸려 있어
                // 안쪽에 두면 모서리에 붙는 배지가 잘려 보이지 않는다.
                Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .clip(CircleShape)
                            .background(
                                when (level) {
                                    AttendanceDayLevel.FULL -> accent
                                    AttendanceDayLevel.PARTIAL -> accent.copy(alpha = 0.30f)
                                    AttendanceDayLevel.NONE -> Color(0xFFF0F0F4)
                                },
                            )
                            .then(if (isToday) Modifier.border(2.dp, accent, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$dayNum",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = when (level) {
                                AttendanceDayLevel.FULL -> Color.White
                                AttendanceDayLevel.PARTIAL -> accent
                                AttendanceDayLevel.NONE -> TextSecondary
                            },
                        )
                    }
                    if (level == AttendanceDayLevel.FULL) {
                        Box(
                            Modifier.align(Alignment.TopEnd)
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(1.dp, accent.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Check, null, tint = accent, modifier = Modifier.size(10.dp))
                        }
                    }
                }
            }
        }
    }
}

/** 월간 출석 달력 (인라인). 일자별 출석 완료도 표시 + 이전/이번 달 이동. */
@Composable
private fun MonthAttendanceCalendar(history: Map<String, Set<String>>, games: List<Game>) {
    val accent = LocalAccent.current
    var monthOffset by remember { mutableIntStateOf(0) } // 0 = 이번 달
    val base = remember(monthOffset) {
        HoyoCalendar.instance().apply { add(java.util.Calendar.MONTH, monthOffset); set(java.util.Calendar.DAY_OF_MONTH, 1) }
    }
    val year = base.get(java.util.Calendar.YEAR)
    val month = base.get(java.util.Calendar.MONTH) // 0-based
    val firstDow = base.get(java.util.Calendar.DAY_OF_WEEK) // 1=일
    val daysInMonth = base.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    val todayKey = DateUtil.hoyoDayKey()

    Surface(color = Color(0xFFF7F8FA), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            // 월 이동
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).clickable { monthOffset-- }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.ChevronLeft, "이전 달", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
                Text("${year}년 ${month + 1}월", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Box(
                    Modifier.size(32.dp).clip(CircleShape).then(if (monthOffset < 0) Modifier.clickable { monthOffset++ } else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.ChevronRight, "다음 달", tint = if (monthOffset < 0) TextSecondary else Color.LightGray, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            // 요일 헤더
            Row(Modifier.fillMaxWidth()) {
                listOf("일", "월", "화", "수", "목", "금", "토").forEach {
                    Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, color = TextSecondary)
                }
            }
            Spacer(Modifier.height(6.dp))
            // 날짜 그리드 (선행 빈칸 + 1..말일)
            val cells: List<Int?> = List(firstDow - 1) { null } + (1..daysInMonth).toList()
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        Box(Modifier.weight(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                val key = "%04d-%02d-%02d".format(year, month + 1, day)
                                val level = AttendanceLogic.dayLevel(history[key].orEmpty(), games)
                                val isToday = key == todayKey
                                Box(
                                    Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when (level) {
                                                AttendanceDayLevel.FULL -> accent
                                                AttendanceDayLevel.PARTIAL -> accent.copy(alpha = 0.30f)
                                                AttendanceDayLevel.NONE -> Color.Transparent
                                            },
                                        )
                                        .then(if (isToday) Modifier.border(1.5.dp, accent, CircleShape) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "$day",
                                        fontSize = 12.sp,
                                        fontWeight = if (level != AttendanceDayLevel.NONE || isToday) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            level == AttendanceDayLevel.FULL -> Color.White
                                            level == AttendanceDayLevel.PARTIAL -> accent
                                            isToday -> accent
                                            else -> TextSecondary
                                        },
                                    )
                                }
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            // 범례
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendDot(accent, "전체 출석")
                LegendDot(accent.copy(alpha = 0.30f), "일부")
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, color = TextSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyGameRow(game: Game, note: LiveNote?, uid: String, checked: Boolean, inProgress: Boolean, onCheckIn: () -> Unit) {
    val accent = LocalAccent.current
    Column(Modifier.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = game.color.toColor().copy(alpha = 0.15f), shape = RoundedCornerShape(10.dp), modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(game.abbr, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = game.color.toColor())
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(game.shortName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (note != null && note.maxResin > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bolt, null, tint = accent, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("${note.resinLabel} ${note.currentResin}/${note.maxResin}", fontSize = 12.sp, color = TextSecondary)
                        if (note.resinRecoveryTime.isNotBlank()) {
                            Text(" · ${note.resinRecoveryTime}", fontSize = 11.sp, color = Color.LightGray, maxLines = 1)
                        }
                    }
                } else {
                    Text(
                        if (uid.isBlank()) "UID 미등록 — 설정에서 등록하세요" else "실시간 노트 동기화 중…",
                        fontSize = 11.sp, color = TextSecondary,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            when {
                inProgress -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                    Spacer(Modifier.width(6.dp))
                    Text("처리 중", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                }
                checked -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "완료", tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("완료", fontSize = 12.sp, color = accent, fontWeight = FontWeight.Bold)
                }
                else -> GldsButton("출석", onClick = onCheckIn, variant = GldsVariant.Secondary, size = GldsSize.XS)
            }
        }
        if (note != null && note.maxResin > 0) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { note.resinRatio },
                color = accent, trackColor = ProgressEmpty,
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
            )
        }
        if (note != null && note.extras.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                note.extras.forEach { NoteStatChip(it) }
            }
        }
    }
}

/** 실시간 노트 부가 통계 칩 (탐사 파견·주간 보스·세진 등). highlight 항목은 강조색으로 채운다. */
@Composable
private fun NoteStatChip(stat: NoteStat) {
    val accent = LocalAccent.current
    val bg = if (stat.highlight) accent.copy(alpha = 0.14f) else Color(0xFFF2F2F6)
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stat.label, fontSize = 10.sp, color = TextSecondary)
            Spacer(Modifier.width(4.dp))
            Text(
                stat.value,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (stat.highlight) accent else TextPrimary,
            )
        }
    }
}
