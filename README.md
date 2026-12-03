# Morphe responsive lyrics layout

Experimental visual-layout add-on for the existing lyrics UI in Music 9.30.53.

- Tablet landscape player (smallest width of at least 600dp and a visible two-pane layout): lyrics in the right-hand queue area, with playback controls on the left.
- Tap the lyrics button to show or hide the panel. Swipe the header to the right to close it.
- The last display choice is stored locally.
- The tablet header’s 차트·추천 menu opens the official Korean weekly Top 100 playlist or YouTube Music’s artist preferences inside the installed music app.

The bundle contains one UI patch targeting the matching existing lyrics classes. It consumes the app's existing rendered lyrics and track metadata. It does not contain a client APK, user data, account configuration, or network configuration.

The build workflow validates the set of exposed patches and publishes a preview only after a successful build. Android-device acceptance and installation compatibility are unverified; preserve the working app while testing.

Source references: [Morphe Patches v2.2.0](https://github.com/MorpheApp/morphe-patches/tree/v2.2.0) and [Morphe patch template](https://github.com/MorpheApp/morphe-patches-template).

The earlier upstream source diff is archived for reference. The standalone implementation is under `addon/`. The new UI code is GPL-3.0-only; the upstream license and NOTICE apply to upstream-derived files.

## 한국어

태블릿 가로 모드에서 왼쪽에는 기존 재생 화면을, 오른쪽에는 가사 또는 재생목록을 표시합니다. 가사 버튼으로 열고 닫기 버튼 또는 가사 패널 상단을 오른쪽으로 미는 동작으로 재생목록으로 돌아갑니다. 빌드와 실제 기기 설치가 확인되기 전에는 기존 앱을 교체하지 마세요.
