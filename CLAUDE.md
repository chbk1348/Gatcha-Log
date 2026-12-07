# Gatcha Log — 작업 지침

## 디자인은 GLDS 가이드를 따른다

화면을 새로 그리거나 고칠 때는 **GLDS 가이드가 기준**이다. Android · iOS 코드, 시안 아티팩트 모두 해당한다.

- 가이드: 「GLDS 가이드」, 현재 기준 2.2(58판, 2026-12-02). 디자인 작업 전에 읽는다.
  - **사본(정본):** 비공개 Vault 레포 `chbk1348/Gatcha-Log-vault` 의 `artifacts/glds-guide/index.html`. 받아서 그 폴더에서 `python3 -m http.server` 를 띄워 연다(폰트 · `inventory.html` 이 같은 폴더에 있다).
  - **원본 링크:** <https://claude.ai/artifact/ShrP9igsU2rBu89X5kw1i3> (옛 링크 N1Eh… 가 사라져 2026-11-30 Vault 사본을 이 링크에 올림 — Vault 를 고친 뒤 같이 올린다) — 이 링크는 claude.ai 계정에 묶여 있어 그 계정을 닫으면 열리지 않는다. 열리지 않으면 Vault 사본을 기준으로 이어서 작업한다.
  - 다른 시안(드롭다운 · 탭 · 칩 · 토스트 · 헤더 · 리딤코드 · 어드민 등)도 같은 레포 `artifacts/` 에 있다. 목록과 원본 링크는 `artifacts/README.md`.
- 가이드에 없는 모양이 필요하면 임의로 만들지 않는다. 먼저 묻고, 정해지면 가이드에 추가한다.
- 가이드와 코드가 어긋난 곳을 보면 알린다. 고친 규격은 가이드에도 반영한다 — 원본 링크가 열리지 않으면 Vault 의 `index.html` 을 직접 고쳐 커밋하고, `artifacts/README.md` 의 판 설명도 같이 고친다.

가이드를 열 수 없을 때를 위한 요약 — 자세한 수치와 예외는 가이드가 우선한다.

- **카드로 감싸지 않는다(Flatten).** 바탕은 흰색 하나. 섹션은 좌우 20 · 위 22 · 아래 20, 섹션 사이는 띠(10 · `#F2F4F6`), 줄 사이는 헤어라인(1 · `#EEF0F2`).
  부품은 `GldsSection` · `GldsBand` · `GldsHairline` — Android `ui/components/GldsSection.kt`, iOS `DesignSystem/GldsSection.swift`.
- **면은 뜻이 있을 때만 남긴다.** 객체 하나를 담는 타일, 색이 정보를 싣는 히어로 · 배너, 모달 · 시트, 컴포넌트. 판단은 가이드의 「Flatten 가이드 ▸ 판단표」를 따른다.
- **컴포넌트는 GLDS 것만 쓴다.** 버튼 `GldsButton`, 입력필드 `GldsTextField`, 탭 `GldsTabs`, 칩 `GldsChip`.
- **글자 하한.** 섹션 제목 17 Bold · 본문 14 · 값 15 Bold · 보조 12.
- **Android 와 iOS 는 같은 값 · 같은 구성.** 한쪽만 고치지 않는다.
- **시안을 코드로 옮길 때는 추측하지 않는다.** 시안이 정하지 않은 칸 · 상태 · 화면은 임의로 채우지 않고, 시안을 먼저 보완해 확인받거나 지금 모양 그대로 둔다.
