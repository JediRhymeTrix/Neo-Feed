# Widget surface parity release gate

For every widget change, verify the standalone app and actual launcher overlay, including the dialog opened from each. Do not use the top-level card as a proxy for the dialog.

1. Use the same provider snapshot and settings on both surfaces. Compare title, current conditions, available metrics and missing-data behavior, units, the full hourly list, attribution, closing, and any external action.
2. With Follow launcher appearance disabled, compare the same custom accent in light and dark mode. Colors, text contrast and styling should match. With it enabled, a different launcher light/dark mode may intentionally change the palette; the content and component styling should still match.
3. Use compact width and large system font. Open, scroll vertically and horizontally, dismiss with both the button and Back, and reopen. On a foldable repeat on the outer and inner screens; note if the launcher closes its own panel on a fold transition.
4. Prefer one renderer per widget dialog. Weather app and launcher both enter WeatherDialogHelper and render WeatherDetailsContent. The app and launcher provide their resolved ColorScheme; they must not inflate separate weather detail layouts.
5. Record fixture/unit coverage and actual device coverage separately. Missing hardware is not a pass.

For stock tiles, run these comparisons twice: without a key (plain ticker, no fabricated data or explanatory text), and with a successful real-data response (matching value, range, date, movement, exchange/currency and data attribution). When offline/rate-limited, do not replace the missing data with a promotional shortcut. Compare tap-to-select points in both dialogs. The chart uses session closes and does not imply a live streaming price.
