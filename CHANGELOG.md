# Changelog

## [0.5.0](https://github.com/Elijah-Dangerfield/Drop2048/compare/v0.4.0...v0.5.0) (2026-12-25)


### Features

* smoother dragging, faster blocks and an Android leaderboard ([#10](https://github.com/Elijah-Dangerfield/Drop2048/issues/10)) ([4cb850d](https://github.com/Elijah-Dangerfield/Drop2048/commit/4cb850d85358aee5d30f9b41ffaeed4a755cfaa6))

## [0.4.0](https://github.com/Elijah-Dangerfield/Drop2048/compare/v0.3.3...v0.4.0) (2026-12-22)


### Features

* **game:** give falling, merging and clearing continuous motion ([d14a155](https://github.com/Elijah-Dangerfield/Drop2048/commit/d14a1554b8ec2eea232331c9ef86451fa75fbb63))
* **game:** light the pressed button and the 2048 as it forms ([4268513](https://github.com/Elijah-Dangerfield/Drop2048/commit/4268513e6323f4152441b63c9db0619d87dc6859))
* **game:** open the store recording from a link ([8ba92ca](https://github.com/Elijah-Dangerfield/Drop2048/commit/8ba92ca5f5bd087901ebd0cc344f0c85b0509864))


### Bug Fixes

* **game:** keep a late tick or a second tap off the next block ([887d74f](https://github.com/Elijah-Dangerfield/Drop2048/commit/887d74ff022815b192ffd468dfbea18ceb9f9194))
* **game:** keep sounds from freezing the board on iOS ([885531e](https://github.com/Elijah-Dangerfield/Drop2048/commit/885531e521fff8d13bfbe820b69f985c1dbe4c74))

## [0.3.3](https://github.com/Elijah-Dangerfield/Drop2048/compare/v0.3.2...v0.3.3) (2026-12-20)


### Bug Fixes

* **android:** update DataStore for devices with 16 KB pages ([9bc7af9](https://github.com/Elijah-Dangerfield/Drop2048/commit/9bc7af9c24f0da30b9347a67f1c69187dc8cfebe))
* **copy:** clarify Pro benefits and use Doublestack throughout the game ([3a01468](https://github.com/Elijah-Dangerfield/Drop2048/commit/3a014689c0c0e9513bd4f389862d7b68493fec28))
* **ios:** open external links and replace the crashing haptics engine ([1cc75f7](https://github.com/Elijah-Dangerfield/Drop2048/commit/1cc75f7ae93f395e80e1ce3704f6cf67348c30ea))
* **ios:** open privacy and store links directly ([de2b80b](https://github.com/Elijah-Dangerfield/Drop2048/commit/de2b80bee550439de6baf760ab727c60d5c982c5))
* **ios:** play timed impacts without starting a Core Haptics engine ([51996d0](https://github.com/Elijah-Dangerfield/Drop2048/commit/51996d0bf9a0b98f0befd918c9d00383781bfc82))
* **tutorial:** keep instructions clear of the controls and banner ([50b9ad3](https://github.com/Elijah-Dangerfield/Drop2048/commit/50b9ad333fcc5540d05bf3a0fcd992d0ab7f02ac))

## [0.3.2](https://github.com/Elijah-Dangerfield/Drop2048/compare/v0.3.1...v0.3.2) (2026-12-16)


### Bug Fixes

* **ads:** remove the banner immediately when Pro activates ([2fba7dd](https://github.com/Elijah-Dangerfield/Drop2048/commit/2fba7dd162e034d0edaf422108d0f790c0110cc0))
* **debug:** preserve the first queued block on game entry ([8ea9c24](https://github.com/Elijah-Dangerfield/Drop2048/commit/8ea9c24be3b96ccc6c980783b773458427a8d6a6))

## [0.3.1](https://github.com/Elijah-Dangerfield/Drop2048/compare/v0.3.0...v0.3.1) (2026-10-02)


### Bug Fixes

* **ios:** do not ask for a phased release on a first version ([4efc721](https://github.com/Elijah-Dangerfield/Drop2048/commit/4efc721079b21f1b7ee85004f90ffd8dc15dd96a))

## [0.3.0](https://github.com/Elijah-Dangerfield/Drop2048/compare/v0.2.0...v0.3.0) (2026-10-02)


### Features

* **ads:** give iOS a banner, which it has never had ([1472ad0](https://github.com/Elijah-Dangerfield/Drop2048/commit/1472ad0f13523def0151d43562c0c5e09ec7797e))
* **game:** banner under the arrows, and draw the arrows instead of typing them ([272af7b](https://github.com/Elijah-Dangerfield/Drop2048/commit/272af7b5c1f5095a042e92ae5e3d2a631514c416))
* **pro:** one save a run for everyone, and Pro skips the video ([30a888c](https://github.com/Elijah-Dangerfield/Drop2048/commit/30a888c4990c73f3a6343dd19a463f6cd5a9ff41))


### Bug Fixes

* **achievements:** inset the badge dialog so its button stops touching the card ([66dbf24](https://github.com/Elijah-Dangerfield/Drop2048/commit/66dbf24d370684732580d4b5b33aa7be31f9ca00))
* **ads:** the iOS banner needs viewinterop, not the legacy interop package ([a1b04ef](https://github.com/Elijah-Dangerfield/Drop2048/commit/a1b04efaebbfa71a90f6e48113cb51858bf18bff))
* **ios:** answer the export compliance question in the plist ([21fcaf9](https://github.com/Elijah-Dangerfield/Drop2048/commit/21fcaf9b205337271e02b2d9a38343f613a89ea1))
* **ios:** declare tracking true with the SDK's real ad domains ([70aac67](https://github.com/Elijah-Dangerfield/Drop2048/commit/70aac6708c5654476bd7fbc95e30700d8ff78b3a))
* **ios:** set NSPrivacyTracking false, the two tracking keys are paired ([93860eb](https://github.com/Elijah-Dangerfield/Drop2048/commit/93860eb5f2732d3ff598cb5b03d3829c8edcccc7))
* **ios:** upload the dSYMs that actually exist, and fail when none do ([aeebade](https://github.com/Elijah-Dangerfield/Drop2048/commit/aeebadeacde7ff0a1dcd8a53318228e6c06c3b0d))
* **shake:** take Sodogku's handler, which fixes three bugs not one ([cdafd9e](https://github.com/Elijah-Dangerfield/Drop2048/commit/cdafd9eb85fb90252f421a8f3c6991ad3d766968))
* **sound:** ship WAV to iOS, which cannot decode Ogg Vorbis ([35f1e16](https://github.com/Elijah-Dangerfield/Drop2048/commit/35f1e166e6a596bdab5915248148f63dc53280a0))

## [0.2.0](https://github.com/Elijah-Dangerfield/Drop2048/compare/v0.1.0...v0.2.0) (2026-09-25)


### ⚠ BREAKING CHANGES

* The Daily Challenge is removed, along with the GameMode discriminator, the daily_result table and the SevenDays and ThirtyDays achievements. PINNED_DIGEST moves a fourth time and SAVE_FORMAT_VERSION goes to 8, so runs saved under the old rules do not resume. Nothing is banked yet: there are no store accounts, no live board and no shipped build.
* **game:** `Input.Nudge`, `EngineConfig.nudgeRows` and `SpeedCurve.softDropMsPerRow` are removed, along with the `speed.nudgeRows` and `speed.softDropMsPerRow` remote keys. Saved runs from earlier builds are refused.

### Features

* **achievements:** add badges, platform leaderboards and sharing, with their call sites ([5fee174](https://github.com/Elijah-Dangerfield/Drop2048/commit/5fee174fd2065359960926eb0433033dad0dff9a))
* add :libraries:cascade, the Drop 2048 game engine ([96e6b92](https://github.com/Elijah-Dangerfield/Drop2048/commit/96e6b9253af45f24768bda55b708e8d3d8a1ddbe))
* **ads:** a house ad network, QA config overrides, and ad tools in the debug menu ([81207c6](https://github.com/Elijah-Dangerfield/Drop2048/commit/81207c6d7202f36e646fa492ef1832a6a087e362))
* **ads:** pick live units from the release channel, not a hand flip ([dabcf3d](https://github.com/Elijah-Dangerfield/Drop2048/commit/dabcf3dd76aa632c2d57b2a6c98f6560276038b9))
* **ads:** record the real AdMob apps and ad units ([a8d2a7c](https://github.com/Elijah-Dangerfield/Drop2048/commit/a8d2a7c6452e1368e82d8ff69d343ae271b3d3a1))
* **ads:** SPEC 12 monetization — rewarded continue, Pro, and gated interstitials ([d8035c7](https://github.com/Elijah-Dangerfield/Drop2048/commit/d8035c7e16a3aac4b5e29d162e2cdde02484b8a0))
* **ads:** wire AdMob on iOS, ported from Sodogku ([9e7cd46](https://github.com/Elijah-Dangerfield/Drop2048/commit/9e7cd46ab5905e033052940aed87c701ec8a71dd))
* **balance:** put the drop clock in the loop and re-cut the opening speed curve ([321070a](https://github.com/Elijah-Dangerfield/Drop2048/commit/321070ab65317fbac9854b845f1fbbcc231cc09c))
* **billing:** wire StoreKit 2 on iOS, ported from Sodogku ([5376c78](https://github.com/Elijah-Dangerfield/Drop2048/commit/5376c78707aeac6e20936112fde3ded3431e7463))
* block palettes, cue pairing and board geometry for the design system ([e6e95b3](https://github.com/Elijah-Dangerfield/Drop2048/commit/e6e95b3dd8b6196f0530717e0053055fdc702ffb))
* **config:** wire every SPEC 10 key through :libraries:config ([96f7c40](https://github.com/Elijah-Dangerfield/Drop2048/commit/96f7c40599c556f48243555adec86f24c27b60b9))
* **daily:** add the Daily Challenge ([c070289](https://github.com/Elijah-Dangerfield/Drop2048/commit/c0702892a8d07219cd109fcb2085b577eec273d3))
* **debug:** the QA menu, and a session that never becomes data ([d47bb2e](https://github.com/Elijah-Dangerfield/Drop2048/commit/d47bb2e4f8af7a48b5f65259a61426889169ccf0))
* **game:** ▼ is a hard drop, soft drop is deleted ([6917a7f](https://github.com/Elijah-Dangerfield/Drop2048/commit/6917a7fa0db1b81145935a9201db68748174360a))
* **game:** build the audio path, pace the cascade by what it is worth ([1e1959a](https://github.com/Elijah-Dangerfield/Drop2048/commit/1e1959a6c75a3b12c661ac523f2ef64b8f30b7c3))
* **game:** playable board with transcript playback ([f34279c](https://github.com/Elijah-Dangerfield/Drop2048/commit/f34279cec10dadd2bfd50622fe29b64914ed3d08))
* **game:** rebuild the game screen on the design system ([fa1ca96](https://github.com/Elijah-Dangerfield/Drop2048/commit/fa1ca963864d74b6f84220d3da859db72eae5963))
* **ios:** add SKAdNetworkItems and update the privacy manifest for ads ([dc1791d](https://github.com/Elijah-Dangerfield/Drop2048/commit/dc1791dfbc6a8d8e0fa559217a8a54d5eed4de5f))
* **leaderboards:** sync achievements to the platform and cut the daily board ([afa4a00](https://github.com/Elijah-Dangerfield/Drop2048/commit/afa4a00e5d5560c173fcabf17f8d1a8079bb72b2))
* **legal:** publish privacy and terms on nightjarlabs.llc ([95ad60f](https://github.com/Elijah-Dangerfield/Drop2048/commit/95ad60fcd0a53138002a21ecdfc66975fdc9e47f))
* make the stats page and the Pro sheet look like the game ([acc948f](https://github.com/Elijah-Dangerfield/Drop2048/commit/acc948f54d583485fed64668eec7061c41802926))
* **progress:** persist runs, resume mid-cascade, and derive every stat ([3197d55](https://github.com/Elijah-Dangerfield/Drop2048/commit/3197d550b12a227909aca7f18f9e479e3f92b776))
* remove the Daily Challenge, make drag the default, and rework the ad policy ([14f0b41](https://github.com/Elijah-Dangerfield/Drop2048/commit/14f0b415e0d5a38c7ad6e2c9226a05d19c615b7f))
* rename the app to Doublestack and rebuild the site around the new icon ([af50438](https://github.com/Elijah-Dangerfield/Drop2048/commit/af50438c0447a3d905080d16cde184b52f8ee58a))
* **settings:** add settings, launch gates and the accessibility wiring ([655167b](https://github.com/Elijah-Dangerfield/Drop2048/commit/655167b481a86d23ad39ccbdba107d09893cbd35))
* **settings:** show the install ID, so a deletion request has a key ([fdb223c](https://github.com/Elijah-Dangerfield/Drop2048/commit/fdb223cf567af7c93a3df26b587afede1ffe792c))
* **telemetry:** commit the Sentry DSN and add the setup script ([5558f70](https://github.com/Elijah-Dangerfield/Drop2048/commit/5558f709f9d6d273e9c66e618465849b2152c707))
* the owner-directive channel, a draggable debug FAB and a QA menu ([8f340ce](https://github.com/Elijah-Dangerfield/Drop2048/commit/8f340ce2131af9ebd2a599d1197688258e6dc63e))
* **tools:** add the balance harness and measure the SPEC 5.3 spawn table ([bc0a4fe](https://github.com/Elijah-Dangerfield/Drop2048/commit/bc0a4fe99b1d2d3d8dfe5da2e8dee5e3b5b62572))
* **tutorial:** teach the nudge with a frozen clock ([ad992b6](https://github.com/Elijah-Dangerfield/Drop2048/commit/ad992b60145172e4352c9a47176fff51a0591744))
* **ui:** adopt the design handoff and add a screenshot harness ([0f843f2](https://github.com/Elijah-Dangerfield/Drop2048/commit/0f843f2f3cf8158620f27168b89f3e3989cb35ac))
* **ui:** one dark theme for every screen, and the defects a player hits first ([e049f95](https://github.com/Elijah-Dangerfield/Drop2048/commit/e049f95aafeedca8ee6fbccc0895e44e6ddd842c))
* **ui:** score counter, chain callout, level bar, danger border and specials ([546eb04](https://github.com/Elijah-Dangerfield/Drop2048/commit/546eb046b0fa8608a2c691295fb06fd01e363240))


### Bug Fixes

* **ads:** apply the serialization plugin in the compose convention, unbreaking iOS boot ([a4a8594](https://github.com/Elijah-Dangerfield/Drop2048/commit/a4a8594bddf3b85b3c46216559c8dfe9b02dfc29))
* **ads:** cap ad content at G on both platforms ([ccc652c](https://github.com/Elijah-Dangerfield/Drop2048/commit/ccc652cd8f08bb555cfe612bf24c08aa6521386e))
* **ads:** catch AdView construction, which composition put outside the guard ([5c3aed7](https://github.com/Elijah-Dangerfield/Drop2048/commit/5c3aed7eeb01241023351df120a552e54c2d1711))
* **ads:** load the banner on the main thread, which crashed 0.1.0+102 ([1f2922b](https://github.com/Elijah-Dangerfield/Drop2048/commit/1f2922bc04895991bb190ed11439d9448d1190a2))
* **cascade:** land merged blocks in the partner's cell in both orientations ([3b14046](https://github.com/Elijah-Dangerfield/Drop2048/commit/3b140463436da7eca54696905e6fcfae8e48def6))
* **game:** pause the run when anything covers the board ([58b0a64](https://github.com/Elijah-Dangerfield/Drop2048/commit/58b0a649e60526a980aadc856ff21e5254805042))
* **ios:** delete the dead camera bridge, which Apple rejected the build for ([bae112d](https://github.com/Elijah-Dangerfield/Drop2048/commit/bae112dca114a8fd608fe9fb90ab0d8c1eca7510))
* **ios:** flatten the icon's alpha and drop the iPad claim ([71faa91](https://github.com/Elijah-Dangerfield/Drop2048/commit/71faa91aba5e7d9945adc6de7b3dfa4a43d311f9))
* **ios:** name the shipped bundle Doublestack, not Drop 2048 ([1e9e78e](https://github.com/Elijah-Dangerfield/Drop2048/commit/1e9e78ea53baded810d6a38b355b8afe546a519e))
* **ios:** present ads from the top of the stack, not the window root ([be9dd79](https://github.com/Elijah-Dangerfield/Drop2048/commit/be9dd797dc6c5389aba485ace3f90f0e0599e160))
* **leaderboards:** stop Game Center drawing a second banner on iOS ([2dba743](https://github.com/Elijah-Dangerfield/Drop2048/commit/2dba7439bfa3e129d0e75fef86d644ae3e7a9585))
* make the app's claims about itself true, and validate R8 ([f893a04](https://github.com/Elijah-Dangerfield/Drop2048/commit/f893a04a29a3129bafc9e230df530a932530c308))
* **scripts:** make setup_legal_sync re-runnable, and check the token ([cac1997](https://github.com/Elijah-Dangerfield/Drop2048/commit/cac199732b990667a25b35d7c912ea4f57f4688e))

## 0.1.0

Initial version.
