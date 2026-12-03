# Morphe responsive lyrics layout

Experimental visual-layout add-on for the existing lyrics UI in Music 9.30.53.

- Portrait player: large lyrics with track header.
- Tablet landscape player: lyrics in the right-hand queue area, with playback controls on the left.
- Tap the lyrics button to show or hide the panel. Swipe the header right in landscape or down in portrait to close it.
- The last display choice is stored locally.

The bundle contains one UI patch targeting the matching existing lyrics classes. It consumes the app's existing rendered lyrics and track metadata. It does not contain a client APK, user data, account configuration, or network configuration.

The build workflow validates the set of exposed patches and publishes a preview only after a successful build. Android-device acceptance and installation compatibility are unverified; preserve the working app while testing.

Source references: [Morphe Patches v2.2.0](https://github.com/MorpheApp/morphe-patches/tree/v2.2.0) and [Morphe patch template](https://github.com/MorpheApp/morphe-patches-template).

The source patch for the upstream layout is retained for development. The standalone implementation is under `addon/`. The new UI code is GPL-3.0-only; the upstream license and NOTICE apply to upstream-derived files.

## 한국어

휴대전화 세로 가사 화면과 태블릿 가로 오른쪽 가사 화면을 실험하는 가사 UI 전용 추가 패치입니다. 버튼으로 가사를 표시하거나 숨기고, 상단 밀기 동작으로 닫을 수 있습니다. 빌드와 실제 기기 설치가 확인되기 전에는 기존 앱을 교체하지 마세요.
