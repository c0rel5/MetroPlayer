## Metro Player 2.19 — the final update

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.19 · New
- **Farewell screen.** Shown once on the first launch.
- **Year in review.** A new tile on the home screen: minutes, plays, top artists and tracks, your most musical month, record day and longest streak. Save the top 25 as a playlist or share a picture (Android 10+; text on older versions).
- **Thank you.** A screen for our listeners and our tester meoww (menu "···" or *about*).
- **Random album.** Menu "···" on the home screen.
- **Gentle sleep timer.** The music now fades out over 10 seconds instead of stopping abruptly.
- Listening history is kept longer, so last year's review stays complete through January.

This is the final update; there will be no more. Thank you for listening. 💙 — corei5

## 2.18
- Google Cast: the phone's volume buttons now control the TV volume while casting (a small "TV volume" toast shows the level).
- Google Cast: disconnecting, or closing the app, now stops the music on the TV too.
- Google Cast: synced lyrics are sent to the TV as captions, so they show on screen in time with the music.

## Metro Player 2.17.6

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.17.6 · Fixed
- **Tabs peeking in from the edge:** on the now playing screen dots and torn-off words of the neighbouring tab (queue, history) showed at the left edge of the lyrics tab. Each tab is now clipped to its own bounds.

## Metro Player 2.17.5

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.17.5 · Fixed
- **Google Cast delay:** the TV no longer lags behind the player. The TV needs a moment to load a track, so the phone's position used to run ahead of the sound. The app now asks the TV for its real position every couple of seconds and aligns the (muted) phone timeline with it.
- Faster response to pause, play and track changes while casting: the sync check now runs every 0.2 s instead of every 0.5 s.
- Quicker track delivery to the TV (larger send buffer, no Nagle delay).
- The guide cat from 2.18 was taken out.

## Metro Player 2.17.4

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.17.4 · Changed
- **Snowflakes:** redrawn again to match the reference: straight arms with two pairs of branches and a soft blurred edge.

## Metro Player 2.17.3

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.17.3 · Changed
- **Snowflakes redrawn:** thick arms with short fir-like branches and soft edges, closer to the OpenVK look.

## Metro Player 2.17.2

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.17.2 · Fixed
- **Build error:** the snowflake backdrop class clashed with the falling-snow class; renamed.

## Metro Player 2.17.1

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.17.1 · Changed
- **Snowflakes can be turned off:** new "background snowflakes" switch in settings.

## Metro Player 2.17

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.17 · New
- **Winter backdrop:** large, soft snowflakes behind the settings and About screens. They stay in place while you scroll.
- **Credits:** a "Happy holidays" greeting (С праздниками вас in Russian).

## Metro Player 2.16.1

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.16.1 · Changed
- **Splash screen:** now has a background of festive window lights, and the "Metro Player" caption is gone, only the logo in the Santa hat remains.

## Metro Player 2.16

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.16 · New
- **Winter splash screen:** for one second at launch the Metro Player logo appears wearing a Santa hat, then fades out. It can be turned off in settings ("launch splash").

## Metro Player 2.15

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.15 · New
- **English interface:** the app now follows your phone's language. Russian stays Russian, any other language shows English. There is no manual switch. English translation by corei5 (see About → credits).
- **"Different song title?" on the lyrics tab:** if the lyrics aren't found because the song is tagged under another name, type the title (and optionally the artist) and search again. It's also available when lyrics are already loaded but wrong.

## Metro Player 2.14.3

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.14.3 · Fixed
- **Build error in the name feature:** the name setter clashed with an auto-generated one; renamed it.

## Metro Player 2.14.2

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.14.2 · Fixed
- **With the loading ring turned off, everything is as before:** the home screen shows the old running dots while the library loads, and the other places show only text.

## Metro Player 2.14.1

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.14.1 · Changed
- **The loading ring can be turned off.** **Settings → home screen → loading ring.** When it is off, the ring is not shown anywhere.

## Metro Player 2.14

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.14 · New
- **One loading indicator for the whole app: a ring of dots like in Windows 8/10.** It is used when the library loads, when searching for devices nearby (in the menu row), when looking for lyrics and while a video clip is being made.
- **A greeting on the home screen.** The first-run setup now asks "how are you called?"; the home screen then says "good morning / good afternoon / good evening / good night, name" depending on the time. It is easy to turn off: **settings → home screen → greeting**, where you can also change the name. Without a name nothing is shown, so after updating from an older version the home screen stays exactly as it was.

## Metro Player 2.13.1

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.13.1 · Fixed
- **Google Cast: errors are no longer silent.** If the device rejects or cannot play a track, the player says so and returns the sound to the phone. While casting, the device list shows a status line ("receiver started", "device is downloading the track", "status: PLAYING"…).
- **Google Cast: correct file types.** `audio/x-flac`, `audio/x-wav` and similar are sent as `audio/flac`, `audio/wav`, which the Google receiver expects, and the built-in server now answers CORS preflight requests.

## Metro Player 2.13

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.13 · New
- **Google Cast support.** Chromecast, Android TV / Google TV and speakers with Google Cast now appear in **···** → **play on TV…** next to DLNA devices, marked "· Cast". It is built into the player (no Google Play services needed) and uses the standard Google receiver. Pause, seeking and track changes are repeated on the device, just like with DLNA.
- AirPlay devices are still only listed as "not supported".

## Metro Player 2.12.1

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.12.1 · Fixed
- **Devices nearby are found more reliably.** The search is now sent through Wi-Fi even when mobile data is on, and asks for more device types.
- **The device list explains what it sees.** TVs that only support Google Cast or AirPlay are shown as "not supported", and if nothing is found the menu says how many replies came from the network.

## Metro Player 2.12

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.12 · New
- **Play on a TV or speaker nearby.** On the *now playing* screen open **···** → **play on TV…**. The player searches your Wi-Fi for DLNA/UPnP devices (most smart TVs, many speakers and receivers), and you pick one from the list. The music then plays on the TV; the phone keeps the queue, lyrics, notification and sleep timer, and pause, seeking and track changes are repeated on the TV. Pick **this phone** to take the sound back.
- The phone and the TV must be on the same Wi-Fi network, and the TV must have DLNA/UPnP (Media Renderer) turned on. Google Cast (Chromecast) and AirPlay are not supported in this version.

## Metro Player 2.11.4

**Install over your current version, no need to uninstall.** Every build is signed with the same key.

### 2.11.4 · Fixed
- **The Discord tile now has the real Discord icon** instead of the hand-drawn one, on all three faces.

## Metro Player 2.11.3

### 2.11.3 · Fixed
- **Cover no longer shrinks and grows when you swipe back to *now playing*.** The bottom bar used to take height from the page while you were on queue/history/lyrics, so the cover was laid out small and then jumped to full size. The bar now lies on top of the pages and nothing is resized.
- **Smoother, no more FPS drops.** Screen transitions and list rows no longer create a full-screen off-screen buffer for the fade. Rows drop their extra layer as soon as they have landed.
- **List animations are back while scrolling.** Rows further down a long list (after the first screenful) now slide in from the side as they appear, quickly and without the 3D turn. They still don't replay when you scroll back.
- **Animations when you switch the file format.** Picking another format in a track list now replays the rows flying in.
- **New Discord tile and icon.** A square tile like the others in *about*, with three faces.

### 2.11.1 · Fixed
- **Entry animations no longer stop working.** Tiles and rows used to fly in only the first time and then never again. Now they fly in every time you open a screen, and every time you swipe to a tab (queue, history), one after another. Scrolling a list does not replay them.
- **The Discord tile is alive now.** It has the Discord icon and flips between three faces like the other tiles in *about*. Tap it to open the project server.

### New in 2.11
- **Discord.** A new tile at the very bottom of *about*: it opens the project server.
- **Snow on the seek bar.** The winter surprise now also lies on the song progress bar, on the part already played, and slowly builds up while the track plays. Rewind and the snow that is now ahead of the slider falls off. The snow on the status bar from 2.10.1 is gone.
- **Tab swiping, again.** The whole-page fade is removed. Pages now slide normally and the rows of the queue and history lists trail slightly behind one another while you swipe, so every row moves the same way and nothing pops in late.

### 2.10.1 · Fixed
- **Video clips: lyrics now match the voice.** The active line used to start sliding into place only when it began, so it was always late. Now it glides in just before it is sung and is already in place on time. Words fill in over the time the line is actually sung (by its length) instead of being stretched over the whole gap to the next line. The picture also stays locked to the sound if the video encoder drops a frame, and the small AAC encoder delay is compensated.
- **Tab animations.** Swiping between *now playing / queue / history / lyrics* is now smooth and the same for every tab: the page fades in and turns following your finger. Neighbouring tabs are prepared in advance, so nothing pops in late or appears half-way.

### New in 2.10
- **Video clips in Metro style.** The clip now looks like the app: a square cover tile with live tiles beside it (a note and the song time), a big title, the artist in the accent color, and karaoke lyrics. The active line glides into place and its words fill in left to right exactly in time with the music. The cover, tiles and title slide in like screens do in the app. Three backgrounds: black, accent color or blurred cover. Without lyrics you get an animated bar visualizer instead.
- **A hint after the setup wizard.** When setup is finished, the home screen scrolls down on its own and a bouncing arrow shows where *all tracks* is.
- **A small winter surprise** is hidden somewhere in the app. ❄

### 2.9 · New
- **Video clips of songs.** Now Playing → "···" → *video clip…*: pick a 10 to 30 second part of the track and get a vertical 720×1280 video with the cover art, title, artist, the song's audio and synced lyrics gliding in time with the music. Choose a blurred-cover or accent-color background. The video is saved to *Movies/MetroPlayer* (Android 10+) and can be shared right away.
- **Setup wizard.** On a fresh install the app now starts with a short Windows-style setup: look, home screen tiles, player features and music access. It is not shown when you simply update from an older version, and you can run it again from Settings.
- **New statistics icon.** The statistics tile now has a pie-chart icon.

### 2.8 · New
- **Icons on the home tiles.** Artists, albums, playlists, favorites, recent, daily mix and statistics now have their own drawn icons next to the numbers. They can be turned off in Settings → *Home screen* → *icons on tiles*.
- **Hide tiles you do not need.** Settings → *Home screen* lets you hide the *daily mix* and *statistics* tiles. Hidden ones stay available from the "···" menu on the home screen.

### 2.7 · New
- **Listening statistics.** A new *statistics* tile: time listened, number of plays, unique tracks and artists, a day-by-day chart, your top tracks and artists, and a listening streak. Choose 7 days, 30 days or all time. A play counts after 30 seconds (or half of a short track).
- **Daily Mix.** A new *daily mix* tile builds a 30-track mix from your listening history: your favorites, new tracks by artists you like, and tracks you have not heard for a while. It stays the same for the whole day and can be rebuilt from the "···" menu.
- **Recently played.** The *recent* list now also shows the track that is playing right now, and the last five tracks appear on the statistics screen.
- **Privacy.** Everything is calculated on your phone, nothing is sent anywhere. You can turn history tracking off or clear it at any time.

### 2.6.2 · Fixed
- The "all tracks" tile shows the normal note icon again. The GIF is used only instead of the "♪" note in the lyrics (intros, instrumental breaks), not in buttons or menus.

### 2.6.1 · Fixed
- **Now Playing:** the lyrics line at the bottom no longer overlaps the buttons on smaller screens. The cover now takes the remaining space and the lyrics line has its own fixed area.
- **Fast scrolling:** long track lists scroll smoother, because each row now does much less work.
- **GIF instead of the note** is now also shown during the intro, long instrumental gaps and at the end of a song (not only on empty lyric lines), and on the "all tracks" tile.

### 2.6 · New
- **Equalizer.** Settings → *Equalizer*: five bands with sliders and twelve ready-made presets (Bass, Treble, V-shape, Rock, Pop, Hip-hop, Electronic, Jazz, Classical, Acoustic, Vocal, Flat). It works on all music in the app.

### 2.6 · Fixed
- The lyrics line under the player buttons no longer jumps or flickers: it has a fixed height and fades smoothly from line to line.
- The custom/default GIF is now shown instead of the "♪" note everywhere in the lyrics, including the neighbouring lines and the Lyrics tab.

### 2.4
> Exactly 25 days ago, on this very day, the first version of Metro Player was released. In those 25 days the app has grown into something that has given me an incredible experience.
>
> I am sincerely proud of my project and of the community.
>
> From today, the MetroPlayer source code is fully open. I hope this decision will be the start of new projects.

- **Two lyric animations to choose from.** Settings → *Lyrics* → *text animation*: the new one (lines glide to the center, words light up one by one) or the classic one (the block of lines slides in).

### Also new since 2.1
- **Custom "note" GIF.** Settings → *GIF instead of the note* → pick your own GIF or image. It is shown in the lyrics during intros and instrumental breaks. One tap restores the default.
- **New cover animation.** Tap the cover on the Now Playing screen: the card flips around its vertical axis and the lyrics appear on the back. The lyrics now glide smoothly — the active line moves to the center while the neighbouring lines shrink and fade.

- **Optional buttons under the cover.** Settings → *buttons under the cover* hides shuffle / repeat / favorite on Now Playing (the "···" menu stays).

- **Default format.** Settings → *default format in lists* (e.g. `.flac`): lists open with that format already selected when it is present.
- **Better lyric animations.** Words light up one by one on the active line, lines scale with a soft spring and fade by distance on both the cover panel and the Lyrics tab.

### Fixed
- List rows no longer fly in again when you scroll back up.
- Tapping a lyric line now seeks to the right place when a sync offset is set (it ignored the offset before).
- The queue now shows the real play order when shuffle is on (it used to show the original order).
- GIFs share one image loader — less memory use and fewer stutters.
- Lyrics were sometimes fetched twice for the same track at the same time.
- New music appears in the library when you return to the app, no restart needed.
