# Weather update
- Fahrenheit now uses mph on both the launcher overlay and in-app weather. Celsius uses km/h.
- Open-Meteo remains the default keyless global provider, with location-local forecast times. Weather data from Open-Meteo (open-meteo.com).
- US National Weather Service is an additional keyless option. It displays a forecast (not an observation), next-24-hour temperature range, and coverage errors where NWS is unavailable.
- OpenWeather remains optional and requires your own valid API key. Uses the Current Weather and 5 Day / 3 Hour Forecast endpoints; current weather still displays if the forecast isn't available.
- Rounded adaptive cards show temperature, conditions, metrics, upcoming forecasts and provider attribution.
- Launcher story cards now use the same read/unread color roles as the app. Overlay opacity is applied once. Optional launcher light/dark can still intentionally differ from the app.
