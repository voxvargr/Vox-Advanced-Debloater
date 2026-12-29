# CleanYourTV integration

Source: https://github.com/Gathin23/cleanyourtv

Pinned revision: `2e51b2920d3c1162cdc1cbbcb760ff745a34e29a` (December 24, 2026 checkout).

CleanYourTV is MIT licensed, copyright 2026 Gathin. The full upstream license is distributed in `app/src/main/assets/cleanyourtv-LICENSE.txt` and accessible from VAD's **CleanYourTV source and licenses** button. Its Outfit font and Fluent Emoji licenses are distributed alongside it as `FONT-LICENSE-OFL.txt` and `ICONS-LICENSE-FLUENT-EMOJI.txt`.

VAD uses a reviewed subset of `examples/tivo-stream-4k/debloat.txt` as package identifiers and descriptions. TalkBack, launchers, Assistant, streaming services, remote/HDMI services and other commented entries are not included in this subset. It generates its own fixed ADB operations and does not download or execute upstream scripts.

The optional bundled launcher is built locally from that pinned source using [tools/build-tivo-launcher.ps1](tools/build-tivo-launcher.ps1). The recipe removes MainActivity's HOME intent filter, sets `stock_home_redirect` to `com.google.android.tvlauncher`, and hides the Inputs pill for this streaming stick. It retains the Leanback entry and upstream Accessibility Home helper. It does not disable the original launcher, change the HOME role, silently enable Accessibility services or grant additional permissions. VAD opens the TV's Accessibility settings for the user to enable the helper. All other launcher sources and its dependencies are upstream's.

Bundled launcher identity: `com.gathin.tvhome`, version 3.8 / code 17, release build signed by the local Android debug key. APK SHA-256: `86196FFFA0CC8864C12C13E9D195BA7CD2ED3FBB67FB3C78672E7E8EB8795BA6`. The binary and its SHA must stay in sync with `CleanTv.APK_SHA`; an inconsistent rebuild is rejected before upload. Existing installations are not overwritten.

The VAD project also uses LibADB Android, Conscrypt, Bouncy Castle and UAD-NG; see README for their upstream links. This notice records the new CleanYourTV integration and is not a complete publication/license audit of all dependencies.
