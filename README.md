# Morphe responsive lyrics layout

Experimental visual-layout add-on for the existing lyrics UI in Music 9.30.53.

- Tablet landscape player (smallest width of at least 600dp and a visible two-pane layout): lyrics in the right-hand queue area, with playback controls on the left.
- Tap the lyrics button to show or hide the panel. Swipe the header to the right to close it.
- The last display choice is stored locally.
- The tablet header’s 차트·추천 menu opens the official Korean weekly Top 100 playlist or YouTube Music’s artist preferences inside the installed music app.

## Morphe Manager on Android

For the regular YouTube Music 9.30.53 APK (`com.google.android.apps.youtube.music`), import this source and use it **together with** the Music source you already use. Select its **Third-party lyrics** patch and this source's **Responsive lyrics (UI only)** in the same run. If your existing source is the WireGuard preview, retain your previous selection there. The preview already contains the base Music patches, so avoid selecting a second copy of those patches from the official bundle. The input selector must show the stock Google package. The older target for prebuilt Music remains available to patchers that accept it.

Manager에서 `소스 → + → 패치 소스 파일 선택`으로 이 릴리스의 `.mpp`를 등록하거나 기존 GitHub 소스를 새로고침하세요. 앱에서 원본 YouTube Music 9.30.53을 선택해 기존 소스의 Third-party lyrics와 이 소스의 Responsive lyrics (UI only)를 함께 체크합니다.

Enable **Default charts country to Korea** to request the Korean chart on entry to Explore → Charts. This separate, opt-in patch works in portrait and landscape and preserves explicit country selections. Chart selection has its normal scope; the personalized Home feed and the WireGuard profile use their existing behavior.

차트 화면에 들어갈 때 대한민국을 기본으로 쓰려면 **Default charts country to Korea**도 체크하세요. 화면 안의 국가 메뉴에서 다른 나라를 고를 수 있습니다. 가사 레이아웃과 별도로 선택할 수 있습니다.

The lyrics patch consumes the app's existing rendered lyrics and track metadata. It does not contain a client APK, user data, account configuration, or network configuration.

The build workflow validates the set of exposed patches and publishes a preview only after a successful build. Android-device acceptance and installation compatibility are unverified; preserve the working app while testing.

Source references: [Morphe Patches v2.2.0](https://github.com/MorpheApp/morphe-patches/tree/v2.2.0) and [Morphe patch template](https://github.com/MorpheApp/morphe-patches-template).

The earlier upstream source diff is archived for reference. The standalone implementation is under `addon/`. The new UI code is GPL-3.0-only; the upstream license and NOTICE apply to upstream-derived files.

## 한국어

태블릿 가로 모드에서 왼쪽에는 기존 재생 화면을, 오른쪽에는 가사 또는 재생목록을 표시합니다. 가사 버튼으로 열고 닫기 버튼 또는 가사 패널 상단을 오른쪽으로 미는 동작으로 재생목록으로 돌아갑니다. 빌드와 실제 기기 설치가 확인되기 전에는 기존 앱을 교체하지 마세요.
