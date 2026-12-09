# Azahar 3D Toggle

A tiny Android app for the AYN Thor that flips Azahar between two setups with one button:

| | Azahar 3D | Azahar 2D |
|---|---|---|
| Render Stereoscopic 3D (`render_3d_which_display`) | On, Secondary Display Only (`3`) | Off (`0`) |
| Stereoscopic 3D Mode (`render_3d`) | Side by Side Full Width (`2`) | unchanged |
| Disable Right Eye Render | `false` | unchanged |
| Depth (`factor_3d`) | the app's 3D depth slider (0–255) | unchanged |
| Swap Screens (`swap_screen`) | `false` | `false` |
| Second display (`secondary_display_layout`) | Top Screen (`1`), the glasses | Bottom Screen (`2`), the Thor's lower screen |
| Main screen layout (`layout_option`) | Custom (`5`): touch screen filling the Thor's lower screen | Single Screen (`1`) |
| Internal Resolution (`resolution_factor`) | the app's 3D resolution (default 3x) | the app's 2D resolution (default 4x) |

**Why Swap Screens stays off in both modes:** Azahar starts every game with its own saved copy of
Swap Screens and ignores `config.ini`, so the app can't change it. Both layouts are built to work
with Swap Screens off, so switching modes never needs a swap press. If the screens ever start
backwards, press Swap Screens once in Azahar and it stays fixed.

In 3D, Azahar runs on the Thor's lower screen. Its custom layout puts the top and bottom screens
in the same rectangle (sized to the lower screen); with Swap Screens off Azahar draws the bottom
screen last, so only the touch screen shows.

It edits `config/config.ini` inside your Azahar user folder and leaves every other line alone.
Values were checked against Azahar 2127.1's source.

![3D active](docs/v11-1-3d-depth.png)

## Updates

The app checks this repo's latest GitHub Release when you open it. When a newer version exists,
a green **Update to vX.Y available** bar appears; press it and Android asks you to confirm the
install. The first time, Android asks you to allow "Azahar 3D Toggle" to install unknown apps.

## Releasing a new version

1. Bump `versionCode` and `versionName` in `version.properties`.
2. Push to `main`.

`.github/workflows/release.yml` builds the APK with `build.sh` and publishes a release tagged
`v<versionName>`. Pushes that don't change the version just build (no new release).

Every build is signed with uber-apk-signer's built-in debug key, so each release installs over the
previous one. (That key is public, which is fine for a personal sideloaded tool.)

## Build locally

`build.sh` uses the Android SDK's tools directly (aapt2, javac, d8) plus uber-apk-signer:

```
SIGNER_JAR=/path/to/uber-apk-signer.jar ./build.sh
```

The Gradle files are there so the project opens in Android Studio for editing. An APK built by
Android Studio is signed with your own debug key, so uninstall the release version before
installing it.

## Install on the Thor

Download the APK from the latest Release, open it, and allow installs from that source when
Android asks. After that, updates come through the app.

## Use

1. **Close Azahar first** (swipe it away in Recents). Azahar keeps settings in memory while open.
2. Open **Azahar 3D Toggle** (from iiSU or the app drawer).
3. First time only: it asks for your Azahar folder. Pick the one shown in
   Azahar > Options > Select User Folder, then tap "Use this folder".
4. Set the **3D depth** with the slider (left/right on the D-pad), or press the number to type
   a value from 0 to 255. It's saved to Azahar right away.
5. Press **Azahar 3D** or **Azahar 2D** (D-pad + A, or touch). B exits.

With **Auto-open: ON**, the app then opens Azahar for you:
- 3D: on the Thor's **lower screen**, so the glasses get the 3D top screen automatically.
  The first time, if more than one extra screen is connected, it asks which one is the
  lower screen and remembers it.
- 2D: on the top screen as usual.

Turn that option off if you'd rather launch games from iiSU.

## Azahar 3D+

If [Azahar 3D+](https://github.com/KisharkGIT/azahar/tree/3d-plus) (Azahar with Toggle 3D /
3D depth hotkeys) is installed, the toggle opens it instead of official Azahar. Both share the same
user folder, so settings and saves are the same.

## Notes

- **From iiSU:** Settings > Games > "Add this app to iiSU's emulator list" adds an "Azahar 3D Toggle"
  entry next to Azahar's in iiSU's `Emuladores/emuladores.json` (originals kept as `.bak`). Pick it for
  3DS in iiSU (Select > Edit Console Settings > Emulator), and every 3DS game in iiSU starts through
  this app: **Auto** (`.PlayAuto`) plays in the glasses in 3D when they're plugged in and in 2D on the
  Thor when not (turn **Auto 3D with the glasses** off in Settings > Games to have it follow the app's
  2D | 3D toggle while the glasses are plugged in); **Always in the glasses** (`.PlayInGlassesActivity`) forces 3D. Other frontends: the
  same activities take the game file as ACTION_VIEW data, like Azahar.
- **Instant Replay (Settings > Instant Replay):** keeps the last 15 s to 2 min of gameplay in memory and
  saves it as an MP4 (Movies/Azahar Replays) from a floating ⏺ Save button on the lower screen or the
  notification. Game sound and mic are optional. Android asks for screen-recording permission when Replay
  starts, and only lets apps record the Thor's top screen. Replays has a player with Share, Delete, a 2D/3D
  view for side-by-side clips, and "Watch in glasses".
- **Notices when Azahar closes:** with Android's Usage access turned on for the app, closing Azahar
  yourself takes the app back to your games.
- **In the glasses while browsing (glasses mode):** the selected game's 3D banner (at its depth) or the
  game list; switch with the lower screen's button or X.
- **3D banners:** the app reads each game's HOME Menu banner model straight from the game file
  (LZ11-packed CGFX: meshes, bones, textures incl. ETC1, texture combiners, the banner's own
  animation) and draws it with OpenGL ES through the HOME Menu's own banner camera. In glasses mode the glasses show the selected game's banner
  while you browse (side by side when they're in 3D mode), the Thor's lower screen shows it too, and
  the game menu has "View 3D banner" with what was found. Encrypted games fall back to the icon.
- **Per-game menu:** hold a game (or press Y) for its own depth, layout and sound, and
  "Add to home screen", a shortcut that starts the game straight in glasses mode.
- **Save backups:** Settings > Save backups zips every game save into `<Azahar folder>/backups`,
  named with the date and time; on by default once a day when you start a game.
- **Lower screen:** while you browse, the Thor's lower screen shows the selected game (tap it to
  start). The app also offers to switch modes when the glasses are plugged in or unplugged.

- **Getting started:** the first time the app opens it walks through everything it needs (Azahar
  folder, games, screens, glasses picture and layout, depth, refresh button, sounds, start mode).
  Settings > "Run Getting started again" brings it back.

- **Home page:** add your games folder in Settings (cog, or Start). The **2D | 3D** toggle at the
  top left picks how games start: 3D opens the game on the Thor's lower screen with the top screen
  in the glasses (it waits for the glasses to be in 3D), 2D opens it normally on the Thor's screens.
  Opening the app never changes the mode by itself.
- **Live depth:** set a button for Azahar's *Cycle Layouts* hotkey. In glasses mode the app limits
  the cycle list to the current layout, so the hotkey just makes Azahar re-read its settings: move
  the depth slider, press the hotkey.

- **Controls not responding?** The Thor sends buttons to the screen that has focus (grey AYN
  button > Focus Mode). In 2D, Azahar runs on the top screen: lock focus to **Top** so tapping the
  touch screen doesn't move the controls. In 3D, Azahar runs on the lower screen: use **Bottom** or
  **Auto**.
- **Games with their own screen settings** (Azahar > Application Settings) ignore the switch. After
  a switch the app shows a yellow button that removes just those screen/3D settings from the game
  files (a copy is kept inside the app first).
- **Lower screen:** screens with a side longer than 2000 pixels (the glasses) are never treated as
  the Thor's lower screen.

- Games with their own **Application Settings** for these options won't follow the switch;
  the app warns you how many there are.
- If the Thor's per-app **Screen Launch** setting for Azahar is fixed to Top or Bottom, it may
  override where this app opens Azahar. Set it to **Auto** if Azahar opens on the wrong screen.
- If the buttons don't control Azahar after it opens on the lower screen, tap the lower screen
  once (the Thor's controls follow the last screen you touched).
- Before the first change the app saves a copy of your original config inside its own storage
  (`config-original.ini`) plus a copy from before each switch.
