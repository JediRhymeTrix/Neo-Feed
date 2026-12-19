# Foldable app smoke test

Use a foldable AVD that reports folding features, or a physical foldable. Start in
the app, not the launcher overlay. Install as an update to test retaining the saved
feed and bookmarks. Enable the offline reader and disable external browser opening
so taps actually exercise the in-app article pane.

1. Cover screen: swipe down the feed, open an article, scroll the story, and use
   Back to verify the feed has not jumped to the top. Bookmark toggle, sort/filter,
   and article actions should remain directly tappable with a long feed title.
2. With the same article and nonzero reader scroll, unfold the device. On a
   medium or larger flat window, the list and reader should appear together; the
   selected story should remain selected and both positions should be retained.
   Fold again: the same story and reading position should remain in a single pane.
3. Toggle Bookmarks, scroll its list independently, and toggle back and forth.
   Each list should retain its own position. Repeat the posture transition with a
   bookmarked article open, then repeat after rotation.
4. In book posture with a separating vertical fold, confirm the pane bodies do
   not straddle the fold. In tabletop posture the app uses a single reading
   pane, not a dedicated top/bottom posture layout.
5. At 150% system font or higher, verify the single-pane fallback, full article
   title in the reader, visible navigation, and TalkBack's selected-story and
   bookmark controls. Repeat with split screen and RTL if available.
6. Open Sources, select a source, resize the window, and verify selection and the
   scroll position in the source list remain after Back.

This matrix describes expected behavior, not recorded device results. Android's
setting for continuing apps on the cover screen and launcher policies can stop
continuity before the application receives a new window.
