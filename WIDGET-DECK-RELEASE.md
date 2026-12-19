# Neo Feed 2012: adaptive widget deck

A wide, usable feed lane shows Weather in the leading column and a stock/sports grid in the other column. The artwork remains its separate image-only banner. One enabled widget does not reserve an empty column; accessibility font size or a narrow lane, such as beside an open article, uses the stacked layout again. The decision uses actual available space after system/hinge insets, not a phone model name.

Only an ordinary single horizontal row equalizes its tile width and measured height. A grid uses its own row measurements, and separately stacked stock and sports rows keep natural sizing. Sorting, individual density controls and full detail modals are preserved.

Check both feed surfaces: open the cover screen, the inner screen, and an inner-screen article pane; toggle single/split rows, use large text, and switch individual widgets off. See docs/widget-parity.md for the existing theme/detail checks.

Finnhub is the default stock provider and uses any existing Finnhub key on the device. In Settings → Micro tiles → Stock data provider, Twelve Data is optional for 5- and 30-session daily charts. Keys remain separate. No key still means a plain ticker with no filler.
