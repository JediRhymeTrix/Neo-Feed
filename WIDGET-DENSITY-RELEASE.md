# Neo Feed 2011: independent widget compactness

Each of Weather, Stocks, Sports and Daily artwork can be set to **Auto**, **Compact**, **Balanced** or **Rich**, independently. Auto uses the space the widget actually has and the current text scale. The same preference affects the in-app feed and launcher feed. Explicit options decide what information is included, not just the font size.

- **Settings → Weather:** weather density controls current-only, metrics, or forecast/source. The existing launcher-only height and detail choices can still override Auto for that surface.
- **Settings → Micro tiles:** choose Stocks and Sports independently. Compact keeps the essentials; higher densities add the stock chart, session date/exchange, or sports schedule/result metadata. A stock with no provider data remains a plain ticker in every mode.
- **Settings → Appearance:** artwork density changes height and background detail only, without adding text or links.

Opening a tile still exposes the full modal regardless of its card density. For release verification, compare both surfaces and the modal separately for each explicit level, Auto at compact and wide widths, light/dark with the same accent, large text, and the data-unavailable states.
