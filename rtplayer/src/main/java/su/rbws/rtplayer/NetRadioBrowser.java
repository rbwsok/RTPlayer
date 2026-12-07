package su.rbws.rtplayer;


import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;
import android.util.AtomicFile;
import java.util.concurrent.TimeUnit;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import de.sfuhrm.radiobrowser4j.AdvancedSearch;
import de.sfuhrm.radiobrowser4j.ConnectionParams;
import de.sfuhrm.radiobrowser4j.EndpointDiscovery;
import de.sfuhrm.radiobrowser4j.RadioBrowser;
import de.sfuhrm.radiobrowser4j.Paging;
import de.sfuhrm.radiobrowser4j.Station;

// работа с интернет радио https://github.com/sfuhrm/radiobrowser4j
public class NetRadioBrowser {

    private static final String databaseName = "database.db";
    private SQLiteDatabase sqlitedb;

    private SQLiteDatabase countryNames() throws IOException {
        if (sqlitedb != null)
            return sqlitedb;
        File file = new File(RTApplication.getContext().getFilesDir(), databaseName);
        AtomicFile asset = new AtomicFile(file);
        if (!file.isFile()) {
            try (InputStream input = RTApplication.getContext().getAssets().open(databaseName)) {
                FileOutputStream output = asset.startWrite();
                try {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1)
                        output.write(buffer, 0, count);
                    asset.finishWrite(output);
                } catch (IOException error) {
                    asset.failWrite(output);
                    throw error;
                }
            }
        }
        sqlitedb = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        return sqlitedb;
    }

    private static final int TIMEOUT_DEFAULT = 5000;
    private static final String AGENT = "mozilla";

    EndpointDiscovery endpointDiscovery;
    Optional<String> endpoint;
    RadioBrowser radioBrowser;
    ConnectionParams.ConnectionParamsBuilder builder;
    public Map<String, Integer> countryCodes, codecs, languages, tags;
    public List<Station> stations;

    private boolean createRadioBrowser() {
        boolean result = false;
        try {
            if (endpointDiscovery == null)
                endpointDiscovery = new EndpointDiscovery(AGENT);
            if (endpoint == null || !endpoint.isPresent())
                endpoint = endpointDiscovery.discover();
            if (!endpoint.isPresent())
                return false;
            if (builder == null) {
                builder = ConnectionParams.builder();
                builder.apiUrl(endpoint.get());
                builder.timeout(TIMEOUT_DEFAULT);
                builder.userAgent(AGENT);
            }
            if (radioBrowser == null) {
                radioBrowser = new RadioBrowser(builder.build());
            }
            result = true;
        } catch (Exception e) {
            Log.i("rtplayer_tag", e.getMessage());
        }

        return result;
    }

    public String getCountry(String code) {
        try (Cursor query = countryNames().rawQuery(
                "SELECT name, full_name FROM countries WHERE alpha2 = ?", new String[]{code})) {
            if (query.moveToFirst()) {
                String name = query.getString(0);
                String fullName = query.getString(1);
                return fullName != null && !fullName.isEmpty() && !fullName.equals(name)
                        ? name + " (" + fullName + ")" : name;
            }
        } catch (IOException | android.database.SQLException error) {
            Log.w("RTPlayer", "Country names unavailable", error);
        }
        return code;
    }

    public boolean getCountryList() {
        CacheDataBase cache = RTApplication.getChacheDataBase();
        countryCodes = cache.getCountryCodes();
        long age = Long.MAX_VALUE;
        try {
            age = System.currentTimeMillis() - Long.parseLong(cache.getSystemParameter("dateCountries"));
        } catch (NumberFormatException ignored) {
            // Missing or invalid timestamp requires a refresh.
        }
        if (!countryCodes.isEmpty() && age >= 0 && age < TimeUnit.DAYS.toMillis(1))
            return true;
        try {
            if (createRadioBrowser()) {
                Map<String, Integer> fresh = radioBrowser.listCountryCodes();
                if (fresh != null && !fresh.isEmpty()) {
                    cache.createCountryCache(fresh);
                    countryCodes = fresh;
                }
            }
        } catch (Exception error) {
            Log.w("RTPlayer", "Country refresh failed", error);
        }
        return !countryCodes.isEmpty();
    }

    public boolean getStations(String country, int offset, int limit) {
        stations = null;
        try {
            if (!createRadioBrowser())
                return false;
            AdvancedSearch search = AdvancedSearch.builder()
                    .countryCode(country).hideBroken(true).build();
            stations = radioBrowser.listStationsWithAdvancedSearch(Paging.at(offset, limit), search);
            return stations != null;
        } catch (Exception error) {
            Log.w("RTPlayer", "Station lookup failed", error);
            radioBrowser = null;
            builder = null;
            endpoint = null;
            return false;
        }
    }
}
