package com.url.shortly.analytics.support;

import com.maxmind.db.MaxMindDbConstructor;
import com.maxmind.db.MaxMindDbParameter;

/**
 * Minimal MMDB record for country lookups: only {@code country.iso_code} is
 * deserialized. Every other field a provider may store (continent, names,
 * geoname ids, provider-specific extras) is skipped by the reader, so
 * schema drift or type quirks elsewhere in the record cannot break the one
 * field FR-10 needs. Both DB-IP Lite and MaxMind GeoLite databases carry
 * the country object under this name.
 */
public final class CountryLookup {

    private final Country country;

    @MaxMindDbConstructor
    public CountryLookup(@MaxMindDbParameter(name = "country") Country country) {
        this.country = country;
    }

    public Country getCountry() {
        return country;
    }

    public static final class Country {

        private final String isoCode;

        @MaxMindDbConstructor
        public Country(@MaxMindDbParameter(name = "iso_code") String isoCode) {
            this.isoCode = isoCode;
        }

        public String getIsoCode() {
            return isoCode;
        }
    }
}
