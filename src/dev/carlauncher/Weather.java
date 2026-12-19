package dev.carlauncher;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/** One tiny request to Open-Meteo (no API key). Sends only rounded coordinates. Call off the main thread. */
final class Weather {
    final float temp;
    final int code;
    final boolean day;

    private Weather(float t, int c, boolean d) { temp = t; code = c; day = d; }

    static Weather fetch(double lat, double lon) {
        HttpURLConnection con = null;
        try {
            String u = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code,is_day&timezone=auto",
                    lat, lon);
            con = (HttpURLConnection) new URL(u).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(8000);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(con.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject cur = new JSONObject(sb.toString()).getJSONObject("current");
            return new Weather((float) cur.getDouble("temperature_2m"), cur.getInt("weather_code"), cur.getInt("is_day") == 1);
        } catch (Exception e) {
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }
}
