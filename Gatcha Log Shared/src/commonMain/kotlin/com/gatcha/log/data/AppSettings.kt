package com.gatcha.log.data

import com.gatcha.log.data.api.RosterSort
import com.gatcha.log.data.api.rosterSortOf
import com.gatcha.log.storage.KeyValueStore

/**
 * 기기 단위 네이티브 설정(계정 무관) — 자동 출석체크·로컬 알림 토글.
 * :app 의 AppSettings(SharedPreferences)를 KeyValueStore(expect/actual) 위에 동일 API 로 이식.
 */
class AppSettings {
    private val prefs = KeyValueStore(PREFS)

    var autoCheckIn: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECKIN, false)
        set(v) { prefs.putBoolean(KEY_AUTO_CHECKIN, v) }

    var notifyResin: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_RESIN, false)
        set(v) { prefs.putBoolean(KEY_NOTIFY_RESIN, v) }

    var notifyAttendance: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_ATTEND, false)
        set(v) { prefs.putBoolean(KEY_NOTIFY_ATTEND, v) }

    /**
     * 캐릭터 상세 진입 시 **속성 효과 연출**. 기본 ON.
     *
     * 장식이라 취향을 탄다 — 매번 보는 화면에서 움직임이 거슬리는 사람도 있고,
     * 배터리·저전력 모드를 신경 쓰는 사람도 있다. 끌 수 있게 둔다.
     */
    var charElementFx: Boolean
        get() = prefs.getBoolean(KEY_CHAR_ELEMENT_FX, true)
        set(v) { prefs.putBoolean(KEY_CHAR_ELEMENT_FX, v) }

    var notifyBudget: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_BUDGET, false)
        set(v) { prefs.putBoolean(KEY_NOTIFY_BUDGET, v) }

    var notifyPickup: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_PICKUP, false)
        set(v) { prefs.putBoolean(KEY_NOTIFY_PICKUP, v) }

    /** 새 게임 공지 알림. 기본 OFF — 공지는 잦을 수 있어 원하는 사람만 켠다. */
    var notifyNews: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_NEWS, false)
        set(v) { prefs.putBoolean(KEY_NOTIFY_NEWS, v) }

    /**
     * 호요랜드 알림(예매 오픈·개막 임박). 기본 ON — **1년에 몇 건뿐이라 소음이 되지 않는다.**
     * 게다가 예매는 놓치면 되돌릴 수 없다(2025 는 3만 6천 장이 완판됐다).
     */
    var notifyHoyoland: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_HOYOLAND, true)
        set(v) { prefs.putBoolean(KEY_NOTIFY_HOYOLAND, v) }

    /**
     * 전투 콘텐츠 시즌 마감 알림(나선 비경·혼돈의 기억 등, D-3/D-1).
     * 기본 ON — 놓치면 그 시즌 보상은 복구 불가라 사후 만회가 안 된다.
     */
    var notifyCombat: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_COMBAT, true)
        set(v) { prefs.putBoolean(KEY_NOTIFY_COMBAT, v) }

    /**
     * 새 앱 버전 알림([NotificationCatalog.appUpdateAlertsActive] — 27.51.1 부터 iOS 도).
     * 기본 ON — APK · IPA 직접 배포라 스토어 자동 업데이트가 없다. 알림이 없으면 앱을 열기 전까지 새 버전을 모른다.
     */
    var notifyAppUpdate: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_APP_UPDATE, true)
        set(v) { prefs.putBoolean(KEY_NOTIFY_APP_UPDATE, v) }

    // ── 방해금지(DnD) — 조용한 시간대엔 알림 보류. 기준 기기 로컬 시각(출석 베이징과 별개). ──
    var notifyDndEnabled: Boolean
        get() = prefs.getBoolean(KEY_DND_ENABLED, false)
        set(v) { prefs.putBoolean(KEY_DND_ENABLED, v) }

    /** 방해금지 시작 시(0~23). 기본 23시. */
    var notifyDndStartHour: Int
        get() = prefs.getInt(KEY_DND_START, 23)
        set(v) { prefs.putInt(KEY_DND_START, v.coerceIn(0, 23)) }

    /** 방해금지 종료 시(0~23). 기본 8시. start>end면 자정 넘김으로 처리. */
    var notifyDndEndHour: Int
        get() = prefs.getInt(KEY_DND_END, 8)
        set(v) { prefs.putInt(KEY_DND_END, v.coerceIn(0, 23)) }

    /** 과소비 리플렉션 넛지(지출 추가 시점) — 예산·평소치 초과면 저장 직전 한 번 더 확인. 기본 ON. */
    var nudgeOverspend: Boolean
        get() = prefs.getBoolean(KEY_NUDGE, true)
        set(v) { prefs.putBoolean(KEY_NUDGE, v) }

    /** 넛지 평소치 기준액(원). 단건 지출이 이 금액 이상이면 충동 결제로 보고 확인. 기본 10만원. */
    var nudgeThreshold: Long
        get() = prefs.getLong(KEY_NUDGE_THRESHOLD, 100_000L)
        set(v) { prefs.putLong(KEY_NUDGE_THRESHOLD, v) }

    /**
     * HoYoLAB 토큰 만료 감지 플래그.
     * 자동 출석에서 AUTH 실패(쿠키 만료) 발생 시 [AutoCheckInRunner] 가 true 로 세팅하고,
     * 재연동(토큰 새로 저장)·자동 출석 재성공 시 false 로 클리어. 홈 상단 배너 표시에 사용.
     */
    var hoyoTokenExpired: Boolean
        get() = prefs.getBoolean(KEY_HOYO_EXPIRED, false)
        set(v) { prefs.putBoolean(KEY_HOYO_EXPIRED, v) }

    /** 리딤코드 교환용 cookie_token 만 만료됐는가 — 위와 따로 만료된다([hoyoLinkAlertOf]). */
    var hoyoRedeemExpired: Boolean
        get() = prefs.getBoolean(KEY_HOYO_REDEEM_EXPIRED, false)
        set(v) { prefs.putBoolean(KEY_HOYO_REDEEM_EXPIRED, v) }

    /**
     * OS 알림 권한 프롬프트를 **실제로 띄운 적** 있는지.
     *
     * Android 의 '영구 거부' 판별에 쓴다: shouldShowRequestPermissionRationale 은 "한 번도 안 물어봄"과
     * "두 번 거부해서 영구 차단됨"을 똑같이 false 로 답한다. 이 플래그로 둘을 가른다 —
     * 물어본 적 있는데 rationale 도 false 면 영구 거부(= 프롬프트가 더는 안 뜨므로 시스템 설정으로만 켤 수 있음).
     *
     * 그러므로 프롬프트를 띄우지 않은 경로(온보딩 "나중에 할게요")에서는 절대 true 로 만들면 안 된다.
     */
    var notifPermAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_PERM_ASKED, false)
        set(v) { prefs.putBoolean(KEY_NOTIF_PERM_ASKED, v) }

    /**
     * 첫 실행 온보딩(앱 소개 4페이지)을 마쳤는지. 로그인보다 앞에 오는 기기 단위 게이트.
     *
     * 기본값이 [hasUsedAppBefore] 인 이유: 이 키가 없던 버전에서 업데이트한 기존 유저에게 온보딩이
     * 새삼 뜨면 안 된다. 저장된 키가 없으면 "앱을 써본 적 있는가"로 판정한다.
     */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, hasUsedAppBefore())
        set(v) { prefs.putBoolean(KEY_ONBOARDING_DONE, v) }

    /**
     * 온보딩 키가 생기기(v27.38.0) 전부터 앱을 써온 유저인지 — 온보딩 재노출 방지용 마이그레이션 판정.
     *
     * **로그인 이력**이 1순위 기준이다. 이 앱은 구글 로그인이 필수라 계정이 저장돼 있으면 확실한 기존 유저다.
     * [notifPermAsked] 는 Android 에서만 기록됐고 iOS 는 OS 권한 상태에만 의존했어서, 이것만 보면
     * **기존 iOS 유저 전원이 온보딩을 다시 보게 된다**(전부 false). 보조 기준으로만 쓴다.
     */
    private fun hasUsedAppBefore(): Boolean = currentAccountId() != "guest" || notifPermAsked

    /**
     * 앱 시작 시 1회 호출 — [hasUsedAppBefore] 판정을 파일에 **굳힌다**.
     *
     * 굳히지 않으면 판정이 매번 다시 계산되는데, 그 근거인 계정 id 는 **로그아웃하면 지워진다**
     * (AuthManager.signOut). 그러면 기존 유저가 로그아웃하는 순간 "앱을 써본 적 없는 사람"이 되어
     * 온보딩이 다시 뜬다. iOS 는 notifPermAsked 를 기록한 적이 없어(전부 false) 곧바로 이 함정에 빠진다.
     *
     * 온보딩을 마친 유저는 [onboardingDone] 에 true 가 명시 저장되므로 영향받지 않는다.
     * 진짜 신규 설치는 hasUsedAppBefore()=false 라 아무것도 쓰지 않고 정상적으로 온보딩을 탄다.
     */
    /**
     * 온보딩이 **화면에 섰을 때** 부른다 — 「아직 안 마쳤다」를 파일에 적어 둔다(키가 없을 때만).
     *
     * 적어 두지 않으면 [onboardingDone] 의 기본값([hasUsedAppBefore])이 온보딩 **도중에** 뒤집힌다: 첫 화면에서 바로
     * 구글 로그인을 했거나(계정이 저장된다) ⑤ 에서 알림 권한을 물은 뒤에 앱을 닫으면, 다음 실행에서 「써 본 적 있는 사람」으로
     * 판정돼 온보딩을 건너뛰고 홈으로 갔다(2026-10-07 제보). 이 키가 생기기 전부터 쓰던 사람은 앱 시작 때
     * [freezeOnboardingVerdict] 가 먼저 true 로 굳히므로, 여기까지 와서 키가 없다면 진짜 처음 켠 사람이다.
     */
    fun markOnboardingStarted() {
        if (!prefs.contains(KEY_ONBOARDING_DONE)) prefs.putBoolean(KEY_ONBOARDING_DONE, false)
    }

    fun freezeOnboardingVerdict() {
        // 키가 **아예 없을 때만**(이 키가 생기기 전 버전에서 업데이트한 경우) 굳힌다. 예전엔 저장된 false 도
        // 덮어써서, 개발자 메뉴 「온보딩 초기화」가 로그인된 기기에서는 재시작하는 순간 되돌려졌다.
        if (!prefs.contains(KEY_ONBOARDING_DONE) && hasUsedAppBefore()) {
            prefs.putBoolean(KEY_ONBOARDING_DONE, true)
        }
    }

    /**
     * 로그인 전 온보딩 ②에서 고른 내 게임 — 내 게임은 계정 데이터([GatchaRepository.loadMyGames])라
     * 로그인 뒤 계정 값이 비어 있을 때만 옮기고 비운다([pendingOnboardingBudget] 와 같은 방식).
     */
    var pendingOnboardingGames: Set<String>
        get() = prefs.getString(KEY_PENDING_ONBOARDING_GAMES, "").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        set(v) { prefs.putString(KEY_PENDING_ONBOARDING_GAMES, v.joinToString(",")) }

    /**
     * 이 기기에서 **첫 클라우드 동기화를 마친 계정 id** 들(쉼표 구분).
     * 로딩 게이트(계정 데이터 불러오는 중)를 띄울지 가르는 기준이다. 예전엔 "로컬에 지출이 있는가"로 갈랐는데,
     * 앱을 켤 때 계정이 한 박자 늦게 복원되면 그 순간엔 아직 게스트 저장소를 보고 있어 **데이터가 있는 계정도
     * 없다고 판단** — 홈이 먼저 뜬 뒤 로딩 화면이 덮였다(9/29). 저장된 값이라 복원 타이밍과 상관없다.
     */
    var syncedAccounts: Set<String>
        get() = prefs.getString(KEY_SYNCED_ACCOUNTS, "").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        set(v) { prefs.putString(KEY_SYNCED_ACCOUNTS, v.joinToString(",")) }

    /**
     * 온보딩 ③에서 고른 월 예산(원). -1 = 없음.
     * 로그인 전에 고르므로 게스트 저장소에 쓰면 로그인할 때 계정 저장소로 바뀌며 사라진다 —
     * 여기 보관했다가 로그인 · 클라우드 복원 직후 계정 예산이 비어 있을 때만 적용한다.
     */
    var pendingOnboardingBudget: Long
        get() = prefs.getLong(KEY_PENDING_ONBOARDING_BUDGET, -1L)
        set(v) { prefs.putLong(KEY_PENDING_ONBOARDING_BUDGET, v) }

    /** 지출 내역 목록을 컴팩트(한 줄)로 표시. 기본 false(기존 — 아이템·결제수단·태그 노출). */
    var spendingCompact: Boolean
        get() = prefs.getBoolean(KEY_SPENDING_COMPACT, false)
        set(v) { prefs.putBoolean(KEY_SPENDING_COMPACT, v) }

    /**
     * 게임 일정 맨 위 콜라보 배너를 펼쳐 볼지. 기본 false — 간략형 한 줄 띠.
     *
     * 기기에 남긴다. 한 번 접은 배너가 페이지를 다시 열 때마다 펼쳐져 있으면 접은 의미가 없다.
     */
    var collabBannerExpanded: Boolean
        get() = prefs.getBoolean(KEY_COLLAB_BANNER_EXPANDED, false)
        set(v) { prefs.putBoolean(KEY_COLLAB_BANNER_EXPANDED, v) }

    /**
     * 보유 캐릭터 정렬 — 세 게임 공통 하나. 이름으로 남기고, 없거나 모르는 값은 등급순([rosterSortOf]).
     * 기기 설정이라 백업 스냅샷에 싣지 않는다. 필터(등급 · 속성 · 운명의 길)는 남기지 않는다.
     */
    var rosterSort: RosterSort
        get() = rosterSortOf(prefs.getString(KEY_ROSTER_SORT, null))
        set(v) { prefs.putString(KEY_ROSTER_SORT, v.name) }



    /** 백그라운드 주기 작업이 필요한지(하나라도 켜져 있으면 스케줄 유지). */
    fun needsPeriodicWork(): Boolean =
        autoCheckIn || notifyResin || notifyAttendance || notifyBudget || notifyPickup ||
            notifyNews || notifyCombat ||
            // 호요랜드 토글은 기본 켜짐인데 행사가 끝나면 목록에서 빠져 끌 수가 없다 — 그 뒤엔 세지 않는다.
            (notifyHoyoland && NotificationCatalog.hoyolandAlertsActive) ||
            (notifyAppUpdate && NotificationCatalog.appUpdateAlertsActive)

    /**
     * 마지막 포그라운드 점검 시각 — 앱을 열 때마다 밀린 알림을 정리하되, 전환할 때마다
     * HoYoLAB 을 두드리지 않도록 최소 간격을 두는 데 쓴다.
     */
    var lastForegroundCheckMillis: Long
        get() = prefs.getLong(KEY_LAST_FG_CHECK, 0L)
        set(v) { prefs.putLong(KEY_LAST_FG_CHECK, v) }

    /**
     * 호요랜드 굿즈 장바구니 — [HoyolandCart.serialize] 형태의 문자열.
     *
     * 담은 것을 저장하는 이유: 처음엔 화면 안에서만 살게 뒀는데, 그러면 목록을 나갔다 오면
     * 비어 있어 **며칠에 걸쳐 고르는 물건**에 쓸 수 없었다. 행사는 나흘이고 굿즈는 그 전부터 본다.
     */
    var hoyolandCartRaw: String
        get() = prefs.getString(KEY_HOYOLAND_CART, "") ?: ""
        set(v) { prefs.putString(KEY_HOYOLAND_CART, v) }

    /**
     * 호요랜드 내 입장권 — [HoyolandEntry.serialize] 형태의 문자열(`날짜\t조` 줄바꿈 구분).
     *
     * 표를 사는 날과 들어가는 날 사이가 2주 넘게 뜨고, 나흘 중 며칠을 가는지도 사람마다 다르다.
     * 화면 안에서만 살면 현장에서 다시 입력해야 하므로 여기 남긴다.
     */
    var hoyolandEntryRaw: String
        get() = prefs.getString(KEY_HOYOLAND_ENTRY, "") ?: ""
        set(v) { prefs.putString(KEY_HOYOLAND_ENTRY, v) }

    /**
     * 장바구니 · 입장권이 **어느 회차 것인지**([HoyolandEvent.editionKey]).
     * 둘 다 회차 구분 없는 키라, 다음 회차 config 가 오면 작년 굿즈 · 날짜가 그대로 남았다.
     * 읽을 때 지금 회차와 다르면 장바구니는 비우고 입장권은 기간 안 날짜만 남긴다.
     */
    var hoyolandEdition: String
        get() = prefs.getString(KEY_HOYOLAND_EDITION, "") ?: ""
        set(v) { prefs.putString(KEY_HOYOLAND_EDITION, v) }

    /**
     * 마지막으로 받아 온 호요랜드 설정 원문(JSON).
     *
     * 첫 프레임을 **번들 기본값이 아니라 마지막으로 본 값**으로 그리려고 둔다. 예전엔 켤 때마다
     * 앱에 박제된 기본값으로 시작해 원격을 받은 뒤 갈아 끼웠는데, 그 사이에 장소 표기 같은 것이
     * 바뀌면 "없던 글자가 잠시 뒤 생기는" 것으로 보였다(2026-09-13 확인).
     *
     * 파싱 실패는 호출부가 번들 기본값으로 떨어뜨린다 — 깨진 값이 저장돼 있어도 화면은 선다.
     */
    var hoyolandConfigRaw: String
        get() = prefs.getString(KEY_HOYOLAND_CONFIG, "") ?: ""
        set(v) { prefs.putString(KEY_HOYOLAND_CONFIG, v) }

    /**
     * 마지막으로 받아 온 호요랜드 「지난 행사」 문서 원문(JSON) — 회차 문서와 따로 둔 문서다(HoyolandApi).
     * [hoyolandConfigRaw] 와 같은 이유로 남긴다: 첫 프레임과 오프라인에서도 마지막으로 본 목록이 선다.
     */
    var hoyolandPastRaw: String
        get() = prefs.getString(KEY_HOYOLAND_PAST, "") ?: ""
        set(v) { prefs.putString(KEY_HOYOLAND_PAST, v) }

    /** 마지막으로 받아 온 운영 공지 원문(JSON) — 첫 프레임에 공지 배너가 바로 서게 남긴다(AppNoticeApi). */
    var appNoticesRaw: String
        get() = prefs.getString(KEY_APP_NOTICES, "") ?: ""
        set(v) { prefs.putString(KEY_APP_NOTICES, v) }

    /** 마지막으로 받아 온 재화 목록 원문(JSON) — 다음 실행의 첫 화면도 어드민 값으로 서게 남긴다(PackageCatalog). */
    var packageCatalogRaw: String
        get() = prefs.getString(KEY_PACKAGE_CATALOG, "") ?: ""
        set(v) { prefs.putString(KEY_PACKAGE_CATALOG, v) }

    /** 개발자 메뉴 「API Ping 조회」의 최근 기록 — 한 회차가 한 줄(ApiPing.encode). */
    var pingLog: String
        get() = prefs.getString(KEY_PING_LOG, "") ?: ""
        set(v) { prefs.putString(KEY_PING_LOG, v) }

    /** 알림 중복 방지용 마지막 발송 키 저장/조회 (예: "budget:2026-05"). */
    /**
     * 알림 중복 방지 표시. **계정에 딸린 것은 계정별로 따로 적는다**(27.52.0) — 예산 · 출석 · 재화 · 픽업 · 전투.
     * 예전엔 전부 기기 단위라, 한 기기에서 두 계정을 쓰면 A 가 받은 예산 초과 알림 때문에 B 는 그 달 알림을 못 받았다.
     * 새 소식 · 앱 업데이트는 계정과 무관하므로 기기 단위 그대로다([isDeviceTag]).
     *
     * 계정별 값이 아직 없으면 예전(기기 단위) 값을 이어 읽는다 — 업데이트 직후 이미 받은 알림이 한꺼번에 다시 오지 않게.
     */
    fun lastNotified(tag: String): String =
        if (isDeviceTag(tag)) prefs.getString("notif_last_$tag", "") ?: ""
        else prefs.getString(accountNotifKey(tag), null) ?: prefs.getString("notif_last_$tag", "") ?: ""

    fun setLastNotified(tag: String, value: String) {
        prefs.putString(if (isDeviceTag(tag)) "notif_last_$tag" else accountNotifKey(tag), value)
    }

    private fun isDeviceTag(tag: String): Boolean = tag.startsWith("news:") || tag == "app_update"
    private fun accountNotifKey(tag: String): String = "notif_last@${currentAccountId()}@$tag"

    companion object {
        private const val PREFS = "gatcha_settings"
        private const val KEY_HOYOLAND_CART = "hoyoland_cart"
        private const val KEY_HOYOLAND_ENTRY = "hoyoland_entry"
        private const val KEY_HOYOLAND_EDITION = "hoyoland_edition"
        private const val KEY_HOYOLAND_CONFIG = "hoyoland_config_raw"
        private const val KEY_HOYOLAND_PAST = "hoyoland_past_raw"
        private const val KEY_APP_NOTICES = "app_notices_raw"
        private const val KEY_PACKAGE_CATALOG = "package_catalog_raw"
        private const val KEY_PING_LOG = "dev_ping_log"
        private const val KEY_AUTO_CHECKIN = "auto_checkin"
        private const val KEY_NOTIFY_RESIN = "notify_resin"
        private const val KEY_NOTIFY_ATTEND = "notify_attendance"
        private const val KEY_NOTIFY_BUDGET = "notify_budget"
        private const val KEY_CHAR_ELEMENT_FX = "char_element_fx"
        private const val KEY_NOTIFY_PICKUP = "notify_pickup"
        private const val KEY_HOYO_EXPIRED = "hoyo_token_expired"
        private const val KEY_HOYO_REDEEM_EXPIRED = "hoyo_redeem_expired"
        private const val KEY_NUDGE = "nudge_overspend"
        private const val KEY_NUDGE_THRESHOLD = "nudge_threshold"
        private const val KEY_NOTIF_PERM_ASKED = "notif_perm_asked"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_PENDING_ONBOARDING_GAMES = "pending_onboarding_games"
        private const val KEY_SYNCED_ACCOUNTS = "synced_accounts"
        private const val KEY_PENDING_ONBOARDING_BUDGET = "pending_onboarding_budget"
        private const val KEY_SPENDING_COMPACT = "spending_compact"
        private const val KEY_COLLAB_BANNER_EXPANDED = "collab_banner_expanded"
        private const val KEY_ROSTER_SORT = "roster_sort"
        private const val KEY_NOTIFY_NEWS = "notify_news"
        private const val KEY_NOTIFY_HOYOLAND = "notify_hoyoland"
        private const val KEY_NOTIFY_COMBAT = "notify_combat"
        private const val KEY_NOTIFY_APP_UPDATE = "notify_app_update"
        private const val KEY_LAST_FG_CHECK = "last_foreground_check"
        private const val KEY_DND_ENABLED = "notify_dnd_enabled"
        private const val KEY_DND_START = "notify_dnd_start"
        private const val KEY_DND_END = "notify_dnd_end"

        /** 인증 저장소 — 호출마다 새로 만들지 않는다(iOS 는 NSUserDefaults 인스턴스 생성이 붙는다). */
        private val authStore by lazy { KeyValueStore("gatcha_auth") }

        /** 현재 로그인 계정 id(gatcha_auth). 비로그인=guest. 백그라운드 컴포넌트가 계정별 저장소를 열 때 사용. */
        fun currentAccountId(): String =
            authStore.getString("account_id", null) ?: "guest"
    }
}
