package org.footlights.riglevel;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;
import android.net.Uri;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local fixture records. Each operation closes its database and cursor. */
final class FixtureNotebook {
    private static final String TABLE = "marks";
    private static final String[] COLUMNS = {
            "id", "fixture", "production", "zone", "note", "measured_at",
            "pitch", "roll", "tolerance", "status", "summary", "origin"
    };
    private static final Pattern LEGACY_ANGLES =
            Pattern.compile("Pitch\\s+([+-]?\\d+(?:\\.\\d+)?)°\\s*/\\s*Roll\\s+([+-]?\\d+(?:\\.\\d+)?)°");
    static final String ALL = "All readings";
    static final String PASS = "Within tolerance";
    static final String ADJUST = "Outside tolerance";
    static final String UNRATED = "No tolerance recorded";
    static final String PHONE = "Phone sensor";
    static final String MANUAL = "Manual entry";
    static final String LEGACY = "Legacy mark";

    private final Context context;

    FixtureNotebook(Context context) {
        this.context = context.getApplicationContext();
    }

    static final class Reading {
        final long measuredAt;
        final Float pitch;
        final Float roll;
        final Float tolerance;
        final String status;
        final String summary;
        final String origin;

        Reading(float pitch, float roll, float tolerance, long measuredAt) {
            this(pitch, roll, tolerance, measuredAt, PHONE);
        }

        Reading(float pitch, float roll, float tolerance, long measuredAt, String origin) {
            this.origin = origin;
            this.measuredAt = measuredAt;
            this.pitch = pitch;
            this.roll = roll;
            this.tolerance = tolerance;
            status = Math.abs(pitch) <= tolerance && Math.abs(roll) <= tolerance ? PASS : ADJUST;
            summary = String.format(Locale.US, "Pitch %+.2f° / Roll %+.2f°", pitch, roll);
        }

        Reading(String summary, long measuredAt) {
            Matcher matcher = LEGACY_ANGLES.matcher(summary);
            boolean numeric = matcher.find();
            this.measuredAt = measuredAt;
            this.pitch = numeric ? Float.valueOf(matcher.group(1)) : null;
            this.roll = numeric ? Float.valueOf(matcher.group(2)) : null;
            this.tolerance = null;
            this.status = UNRATED;
            this.summary = summary;
            this.origin = LEGACY;
        }

        private Reading(Cursor cursor) {
            measuredAt = cursor.getLong(5);
            pitch = cursor.isNull(6) ? null : cursor.getFloat(6);
            roll = cursor.isNull(7) ? null : cursor.getFloat(7);
            tolerance = cursor.isNull(8) ? null : cursor.getFloat(8);
            status = cursor.getString(9);
            summary = cursor.getString(10);
            origin = cursor.getString(11);
        }
    }

    static final class Mark {
        final long id;
        final String fixture;
        final String production;
        final String zone;
        final String note;
        final Reading reading;

        Mark(Cursor cursor) {
            id = cursor.getLong(0);
            fixture = cursor.getString(1);
            production = cursor.getString(2);
            zone = cursor.getString(3);
            note = cursor.getString(4);
            reading = new Reading(cursor);
        }
    }

    private static ContentValues metadata(String fixture, String production, String zone, String note) {
        ContentValues values = new ContentValues();
        values.put("fixture", fixture);
        values.put("production", production);
        values.put("zone", zone);
        values.put("map_zone", zoneKey(zone));
        values.put("note", note);
        return values;
    }

    private static long insert(SQLiteDatabase db, String fixture, String production, String zone,
            String note, Reading reading) {
        ContentValues values = metadata(fixture, production, zone, note);
        values.put("measured_at", reading.measuredAt);
        values.put("pitch", reading.pitch);
        values.put("roll", reading.roll);
        values.put("tolerance", reading.tolerance);
        values.put("status", reading.status);
        values.put("summary", reading.summary);
        values.put("origin", reading.origin);
        return db.insertOrThrow(TABLE, null, values);
    }

    long save(String fixture, String production, String zone, String note, Reading reading) {
        try (Store db = new Store(context)) {
            return insert(db.getWritableDatabase(), fixture, production, zone, note, reading);
        }
    }

    boolean update(long id, String fixture, String production, String zone, String note) {
        try (Store db = new Store(context)) {
            return db.getWritableDatabase().update(TABLE, metadata(fixture, production, zone, note),
                    "id = ?", new String[] {Long.toString(id)}) == 1;
        }
    }

    boolean delete(long id) {
        try (Store db = new Store(context)) {
            return db.getWritableDatabase().delete(TABLE, "id = ?", new String[] {Long.toString(id)}) == 1;
        }
    }

    List<Mark> find(String search, String status, int limit) {
        String pattern = "%" + search.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String clause = "(fixture LIKE ? ESCAPE '\\' OR production LIKE ? ESCAPE '\\'"
                + " OR zone LIKE ? ESCAPE '\\' OR note LIKE ? ESCAPE '\\')";
        String[] arguments = {pattern, pattern, pattern, pattern};
        if (!ALL.equals(status)) {
            clause += " AND status = ?";
            arguments = new String[] {pattern, pattern, pattern, pattern, status};
        }
        List<Mark> result = new ArrayList<>();
        try (Store db = new Store(context); Cursor rows = db.getReadableDatabase().query(
                TABLE, COLUMNS, clause, arguments, null, null, "id DESC", Integer.toString(limit))) {
            while (rows.moveToNext()) result.add(new Mark(rows));
        }
        return result;
    }

    static final String[] STAGE_ZONES = {
        "Upstage right", "Upstage centre", "Upstage left",
        "Midstage right", "Centre stage", "Midstage left",
        "Downstage right", "Downstage centre", "Downstage left"
    };
    // An older held reading may be saved after a newer one. Break timestamp ties by insertion ID.
    private static final String LATEST_POINT = "m.id = (SELECT n.id FROM marks n"
            + " WHERE n.production = m.production COLLATE NOCASE AND n.map_zone = m.map_zone"
            + " AND n.fixture = m.fixture COLLATE NOCASE ORDER BY n.measured_at DESC, n.id DESC LIMIT 1)";

    static final class ZoneTotals {
        int fixtures;
        int adjust;
        int pass;
    }

    private static String zoneKey(String zone) {
        return zone.trim().toLowerCase(Locale.ROOT).replace('-', ' ')
                .replaceAll("\\s+", " ").trim().replace("center", "centre");
    }

    List<String> productions() {
        List<String> names = new ArrayList<>();
        try (Store db = new Store(context); Cursor rows = db.getReadableDatabase().rawQuery(
                "SELECT production FROM marks GROUP BY production COLLATE NOCASE ORDER BY production COLLATE NOCASE", null)) {
            while (rows.moveToNext()) names.add(rows.getString(0));
        }
        return names;
    }

    ZoneTotals[] mapTotals(String production) {
        ZoneTotals[] totals = new ZoneTotals[STAGE_ZONES.length + 1];
        for (int i = 0; i < totals.length; i++) totals[i] = new ZoneTotals();
        String sql = "SELECT m.map_zone, COUNT(*), SUM(m.status = ?), SUM(m.status = ?) FROM marks m WHERE "
                + LATEST_POINT;
        List<String> args = new ArrayList<>();
        args.add(ADJUST);
        args.add(PASS);
        if (production != null) {
            sql += " AND m.production = ? COLLATE NOCASE";
            args.add(production);
        }
        try (Store db = new Store(context); Cursor groups = db.getReadableDatabase().rawQuery(
                sql + " GROUP BY m.map_zone", args.toArray(new String[0]))) {
            while (groups.moveToNext()) {
                String key = groups.getString(0);
                int index = 0;
                while (index < STAGE_ZONES.length && !STAGE_ZONES[index].equalsIgnoreCase(key)) index++;
                ZoneTotals group = totals[index];
                group.fixtures += groups.getInt(1);
                group.adjust += groups.getInt(2);
                group.pass += groups.getInt(3);
            }
        }
        return totals;
    }

    List<Mark> zonePage(String production, int zone, boolean history, boolean adjustOnly, int offset, int limit) {
        List<String> args = new ArrayList<>();
        String where;
        if (zone == STAGE_ZONES.length) {
            String[] placeholders = new String[STAGE_ZONES.length];
            java.util.Arrays.fill(placeholders, "?");
            where = "m.map_zone NOT IN (" + android.text.TextUtils.join(",", placeholders) + ")";
            for (String named : STAGE_ZONES) args.add(zoneKey(named));
        } else {
            where = "m.map_zone = ?";
            args.add(zoneKey(STAGE_ZONES[zone]));
        }
        if (production != null) {
            where += " AND m.production = ? COLLATE NOCASE";
            args.add(production);
        }
        if (!history) {
            where += " AND " + LATEST_POINT;
            if (adjustOnly) {
                where += " AND m.status = ?";
                args.add(ADJUST);
            }
        }
        List<Mark> page = new ArrayList<>();
        try (Store db = new Store(context); Cursor rows = db.getReadableDatabase().query(
                "marks AS m", COLUMNS, where, args.toArray(new String[0]), null, null,
                "m.measured_at DESC, m.id DESC", offset + "," + limit)) {
            while (rows.moveToNext()) page.add(new Mark(rows));
        }
        return page;
    }

    Mark previous(Mark current) {
        String match = "fixture = ? COLLATE NOCASE AND production = ? COLLATE NOCASE AND map_zone = ?";
        String id = Long.toString(current.id);
        String[] arguments;
        String order;
        if (current.reading.measuredAt > 0) {
            String time = Long.toString(current.reading.measuredAt);
            match += " AND ((measured_at > 0 AND (measured_at < ? OR (measured_at = ? AND id < ?)))"
                    + " OR (measured_at = 0 AND id < ?))";
            arguments = new String[] {current.fixture, current.production, zoneKey(current.zone), time, time, id, id};
            order = "measured_at DESC, id DESC";
        } else {
            match += " AND id < ?";
            arguments = new String[] {current.fixture, current.production, zoneKey(current.zone), id};
            order = "id DESC";
        }
        try (Store db = new Store(context); Cursor rows = db.getReadableDatabase().query(
                TABLE, COLUMNS, match, arguments, null, null, order, "1")) {
            return rows.moveToFirst() ? new Mark(rows) : null;
        }
    }

    int export(Uri document) throws IOException {
        int count = 0;
        SimpleDateFormat isoTime = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        isoTime.setTimeZone(TimeZone.getTimeZone("UTC"));
        try (Store db = new Store(context);
                Cursor rows = db.getReadableDatabase().query(TABLE, COLUMNS, null, null, null, null, "id DESC");
                Writer csv = csvWriter(document)) {
            csv.write("fixture,production,zone,measured_utc,pitch_deg,roll_deg,tolerance_deg,status,note,reading,source\r\n");
            while (rows.moveToNext()) {
                Mark mark = new Mark(rows);
                Reading reading = mark.reading;
                String time = reading.measuredAt > 0 ? isoTime.format(new Date(reading.measuredAt)) : "";
                String[] cells = {literal(mark.fixture), literal(mark.production), literal(mark.zone), time,
                        number(reading.pitch), number(reading.roll), number(reading.tolerance),
                        reading.status, literal(mark.note), literal(reading.summary), reading.origin};
                for (int i = 0; i < cells.length; i++) {
                    if (i > 0) csv.write(',');
                    csv.write('"');
                    csv.write(cells[i].replace("\"", "\"\""));
                    csv.write('"');
                }
                csv.write("\r\n");
                count++;
            }
        }
        return count;
    }

    private Writer csvWriter(Uri document) throws IOException {
        OutputStream stream = context.getContentResolver().openOutputStream(document, "wt");
        if (stream == null) throw new IOException("Document provider returned no output stream");
        return new OutputStreamWriter(stream, StandardCharsets.UTF_8);
    }

    static String number(Float value) {
        if (value == null || value.isInfinite() || value.isNaN()) return "";
        return new BigDecimal(value.toString()).stripTrailingZeros().toPlainString();
    }

    // Spreadsheet programs can interpret user-entered text as a formula.
    private static String literal(String value) {
        String trimmed = value.trim();
        return !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0 ? "'" + value : value;
    }

    private static void createMapIndexes(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX marks_point ON marks(production COLLATE NOCASE, map_zone,"
                + " fixture COLLATE NOCASE, measured_at DESC, id DESC)");
        db.execSQL("CREATE INDEX marks_zone_time ON marks(map_zone, measured_at DESC, id DESC)");
    }

    private static final class Store extends SQLiteOpenHelper {
        private final Context context;

        Store(Context context) {
            super(context, "fixture-notebook.db", null, 3);
            this.context = context;
        }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE marks (id INTEGER PRIMARY KEY, fixture TEXT NOT NULL,"
                    + " production TEXT NOT NULL, zone TEXT NOT NULL, note TEXT NOT NULL,"
                    + " measured_at INTEGER NOT NULL, pitch REAL, roll REAL, tolerance REAL,"
                    + " status TEXT NOT NULL, summary TEXT NOT NULL, origin TEXT NOT NULL, map_zone TEXT NOT NULL)");
            String old = context.getSharedPreferences("measurement-book", Context.MODE_PRIVATE)
                    .getString("entries", "");
            String[] lines = old.split("\\n");
            for (int i = lines.length - 1; i >= 0; i--) {
                if (lines[i].trim().isEmpty()) continue;
                int separator = lines[i].lastIndexOf("  •  ");
                String fixture = separator >= 0 ? lines[i].substring(0, separator) : lines[i];
                String sample = separator >= 0 ? lines[i].substring(separator + 5) : "Legacy measurement";
                insert(db, fixture, "", "", "", new Reading(sample, 0));
            }
            createMapIndexes(db);
        }

        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 1 || newVersion != 3) {
                throw new IllegalStateException("Unsupported fixture notebook schema upgrade");
            }
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE marks ADD COLUMN origin TEXT NOT NULL DEFAULT 'Phone sensor'");
                db.execSQL("UPDATE marks SET origin = 'Legacy mark' WHERE tolerance IS NULL");
            }
            db.execSQL("ALTER TABLE marks ADD COLUMN map_zone TEXT NOT NULL DEFAULT ''");
            try (Cursor rows = db.rawQuery("SELECT id, zone FROM marks ORDER BY id", null);
                    SQLiteStatement update = db.compileStatement("UPDATE marks SET map_zone = ? WHERE id = ?")) {
                while (rows.moveToNext()) {
                    update.bindString(1, zoneKey(rows.getString(1)));
                    update.bindLong(2, rows.getLong(0));
                    update.execute();
                }
            }
            createMapIndexes(db);
        }
    }
}
