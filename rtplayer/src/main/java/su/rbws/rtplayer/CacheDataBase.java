package su.rbws.rtplayer;

import static android.content.Context.MODE_PRIVATE;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import java.io.File;
import java.util.HashMap;
import java.util.Map;


public class CacheDataBase {


    private static final String databaseName = "cache.db";
    private SQLiteDatabase sqlitedb;
    String databasePath = "";

    public CacheDataBase() {
        File f = RTApplication.getContext().getDataDir();
        databasePath = FileUtils.includePathDelimiter(f.getAbsolutePath()) + databaseName;

        checkCacheDataBase();
    }

    private static final String createSystem = "create table if not exists [systemOptions] ([name] text not null, [value] text not null);";
    private static final String createCountries = "create table if not exists [countries] ([name] text not null, [code] int not null);";
    private static final String createCountryIndex = "create index if not exists [countries_index] on [countries] ('name' desc);";

    private void open() {
        sqlitedb = RTApplication.getContext().openOrCreateDatabase(databasePath, MODE_PRIVATE, null);
    }

    private void close() {
        sqlitedb.close();
    }

    private void checkCacheDataBase() {
        open();
        try {
            sqlitedb.execSQL(createSystem);
            sqlitedb.execSQL(createCountries);
            sqlitedb.execSQL(createCountryIndex);
        }
        finally {
            close();
        }
    }

    public Map<String, Integer> getCountryCodes() {
        Map<String, Integer> result = new HashMap<>();
        int indexName, indexCode;

        open();
        try (Cursor query = sqlitedb.rawQuery("select * from [countries];", null)) {
            if (query.moveToFirst()) {
                indexName = query.getColumnIndex("name");
                indexCode = query.getColumnIndex("code");

                while (query.moveToNext()) {
                    result.put(query.getString(indexName), query.getInt(indexCode));
                }
            }
        }
        finally {
            close();
        }

        return result;
    }

    public void createCountryCache(Map<String, Integer> list) {
        open();
        try {
            sqlitedb.beginTransaction();
            try (SQLiteStatement statement = sqlitedb.compileStatement(
                    "INSERT INTO countries (name, code) VALUES (?, ?)")) {
                sqlitedb.delete("countries", null, null);
                for (Map.Entry<String, Integer> entry : list.entrySet()) {
                    statement.bindString(1, entry.getKey());
                    statement.bindLong(2, entry.getValue());
                    statement.executeInsert();
                }
                sqlitedb.delete("systemOptions", "name = ?", new String[]{"dateCountries"});
                sqlitedb.execSQL("INSERT INTO systemOptions (name, value) VALUES (?, ?)",
                        new String[]{"dateCountries", Long.toString(System.currentTimeMillis())});
                sqlitedb.setTransactionSuccessful();
            } finally {
                sqlitedb.endTransaction();
            }
        } finally {
            close();
        }
    }

    public String getSystemParameter(String name) {
        String result = "";
        int indexValue;

        open();

        try (Cursor query = sqlitedb.rawQuery("select * from [systemOptions] where [name] = ?;", new String[] {name})) {
            if (query.moveToFirst()) {
                indexValue = query.getColumnIndex("value");
                result = query.getString(indexValue);
            }
        }
        finally {
            close();
        }

        return result;
    }
}
