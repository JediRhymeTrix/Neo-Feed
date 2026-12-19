# Neo Feed 2013: useful space on the unfolded feed

When Weather and trackers share the wide deck, the shorter column can use the space for additional information from the data already on screen. Both directions are supported. The comparison uses natural content height, then assigns a bounded height allowance to at most one side. Small gaps and missing data do not cause cards to stretch, and the app does not fetch more data to fill a gap.

Text-only story cards retain their own height. In the wide launcher feed, independent article columns let the next article follow a short story without forcing it to match its taller neighbor. The ordinary one-row widget mode keeps the equal-sized tiles specified for that mode; folded layout and detail modals are unchanged.

Test on both surfaces with weather shorter and taller than the tracker grid; test again with missing weather data, ticker-only stocks, explicit compactness, large type, and a fold or rotate. Check short plain-text stories next to image-heavy stories, as well as restoring scroll position. See docs/widget-parity.md for theme and dialog checks.

Stock cards display the signed percentage beside the ticker, with the price below. Absolute and percentage changes are still available in the shared details modal. Missing percentage/quote data is not fabricated.
