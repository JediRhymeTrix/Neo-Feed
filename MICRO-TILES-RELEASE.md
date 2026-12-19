# Micro tiles update
Enable either row in Settings → Micro tiles. Both the app and launcher overlay use the same local lists.

- Stocks: start with a curated set of popular symbols, or enter your own comma-separated symbols. Without a key these are quote shortcuts. Configure Finnhub quotes in Settings for personal use. When quotes are available, the displayed watchlist is sorted by absolute percentage move and each quote includes its provider timestamp. This is not a marketwide movers feed or live-trading data.
- NFL: defaults use the existing weather city where it matches a supported metro, or a small set of popular teams. Enter other team codes to customize. The tiles display upcoming games and posted scores from nflverse, not a live scoreboard.
- [nflverse data](https://github.com/nflverse/nflverse-data/releases/tag/schedules) and [licensing](https://github.com/nflverse#licensing). [Finnhub quote API](https://finnhub.io/docs/api/quote).
- No additional location permission, no background polling, and no quote API request without a key. Enabled feeds refresh on opening, share a process cache across surfaces, and apply a cooldown. Finnhub tokens are device-encrypted, excluded from backup, and never sent to other hosts.
