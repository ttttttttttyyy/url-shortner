# Geo test fixture

`dbip-country-lite-test.mmdb` is DB-IP's stripped-down test version of the
IP-to-Country Lite database (CC BY 4.0), as shipped in Django's GIS test
data (`tests/gis_tests/data/geoip2/` upstream). Only for tests — production
databases are downloaded at runtime and never committed.

Known answer used by the GeoIP tests: `2.125.160.216` → country `GB`
(network `2.120.0.0/13`). Most other addresses are intentionally absent.
