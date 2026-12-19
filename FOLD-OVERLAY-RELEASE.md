# Foldable launcher overlay

This overlay responds to the measured panel, not a device-name guess: narrow widths stack header actions above a one-column feed; larger panels use a two-column full-width feed when text scaling permits. Rotation and live resizing keep the current article's position where possible. When a launcher recreates the overlay in the same service session, the article ID and offset, bookmarks mode, collapsed header, and widget-row scroll offsets are retained for up to five minutes. The state is session-only and is not saved to disk.

System bars, gesture navigation and window-reported cutouts are respected. A separating obstruction is avoided only when Android exposes its actual geometry to the launcher panel. Neo Feed's launcher integration does not receive the launcher's Activity hinge coordinates on every OS/launcher, so it does not assume that the fold is at the center of the window.

Physical check (requires a foldable and a compatible launcher): open Neo Feed in the launcher, scroll beyond the header, change cover/inner displays, rotate both ways, and verify position, swipe-back behavior, stock/sports rows, bookmarks, article action targets, weather details and gesture navigation. Repeat with larger font scaling and verify that an exposed cutout does not obscure controls. These hardware results are not claimed by the unit fixtures.
