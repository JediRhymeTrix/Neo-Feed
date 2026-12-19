# Neo Feed 2010: weather dialog parity

The app and launcher now show the same weather dialog from both widget cards. The launcher no longer inflates its separate default-theme XML dialog. Both dialogs use the selected feed palette and styling, with the launcher light/dark override respected when deliberately enabled.

The shared dialog includes conditions, available feels-like reading, humidity, wind, precipitation amount and chance as separate values, high and low, hourly forecast, and provider attribution. Metrics wrap on narrow windows and the dialog scrolls with larger text.

See docs/widget-parity.md for the two-surface checks. Release and JVM tests are not on-device testing.

Stock cards stay as a ticker only without market history. If opted in, the same chart preview and themed stock detail panel appear in both places, with 5- and 30-trading-session ranges, selectable closes, exchange/currency, daily change, and actual available OHLC and volume. Add a personal Twelve Data key under Settings → Micro tiles. Prior Finnhub credentials are not used for the new history provider. Charts show daily market data, not a realtime feed.
