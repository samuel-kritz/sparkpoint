# Park Fire, July 2024

A SparkPoint recording of the start of the Park Fire, which began near Chico,
California, on 24 July 2024. It covers 23 July to 1 August 2024 (UTC), from
latitude 36.8 to 48.6 and longitude -123.8 to -119.9. That is all of
[almond-chain.xml](../../almond-chain.xml) and the 100 km around it that
[rules.xml](../../rules.xml) looks at. It reaches further north than the chain
does now, because the chain's bee supplier was in Seattle when it was made.

The span starts a day before the fire, because an evaluation needs the day
before it: use `--at` and `--from` times from `2024-07-24T00:00:00Z`.

It holds 16,569 fire detections, 39,730 air-quality readings and 2,989
air-quality forecasts. The area reaches Washington, so it has the Oregon fires of that week
too. Suomi NPP was out from 24 to 28 July (it has no detections anywhere in the
United States), so those days rest on NOAA-20 alone.

## Where the data comes from

- Fire detections: NASA FIRMS yearly country files, VIIRS 375 m on Suomi NPP
  and NOAA-20, 2024. Only detections marked as vegetation fires are kept.
- Air quality: EPA AirNow hourly files (`HourlyAQObs`). AirNow data is
  preliminary and has not been fully verified. The recording keeps the highest
  AQI across pollutants for each monitor and hour.
- Forecasts: EPA AirNow daily files (`reportingarea.dat`), the highest AQI
  across pollutants for each forecast area, day and issue date. Where the agency
  forecast only a category, such as "Moderate", the recording has the category's
  lowest AQI, 51. AirNow gives no issue time, so each counts as issued at
  22:00 UTC on its issue date, when AirNow says all are complete.

## How it was made

Made on 24 December 2026 from files downloaded that day: about 350 MB, no key
needed. From the repository root, after `./mvnw verify`, with the files going to
a `bulk` folder outside the repository:

```bash
mkdir -p ../bulk/airnow ../bulk/forecasts
for s in snpp jpss1; do
  curl -f -o ../bulk/$s.csv https://firms.modaps.eosdis.nasa.gov/data/country/viirs-$s/2024/viirs-${s}_2024_United_States.csv
done
for day in 20240723 20240724 20240725 20240726 20240727 20240728 20240729 20240730 20240731; do
  curl -f -o "../bulk/airnow/HourlyAQObs_${day}#1.dat" "https://files.airnowtech.org/airnow/2024/$day/HourlyAQObs_${day}[00-23].dat"
done
curl -f -o ../bulk/airnow/HourlyAQObs_2024080100.dat https://files.airnowtech.org/airnow/2024/20240801/HourlyAQObs_2024080100.dat
for day in 20240723 20240724 20240725 20240726 20240727 20240728 20240729 20240730 20240731 20240801; do
  curl -f -o "../bulk/forecasts/reportingarea_$day.dat" "https://files.airnowtech.org/airnow/2024/$day/reportingarea.dat"
done
```

```bash
java -jar sparkpoint-server/target/sparkpoint.jar record --fires ../bulk/snpp.csv --fires ../bulk/jpss1.csv --air ../bulk/airnow --forecasts ../bulk/forecasts --area 36.8,-123.8,48.6,-119.9 --from 2024-07-23T00:00:00Z --to 2024-08-01T00:00:00Z --out park-fire-2024
```

The recorder does not download anything itself, and stops if an hour or a day is missing.
