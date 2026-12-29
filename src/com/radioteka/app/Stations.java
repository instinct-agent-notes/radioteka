package com.radioteka.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class Stations {

    public static List<Station> load(Context ctx) {
        List<Station> out = new ArrayList<Station>();
        try {
            InputStream in = ctx.getAssets().open("stations.json");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[8192];
            int n;
            while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
            in.close();
            JSONArray arr = new JSONArray(new String(buf.toByteArray(), "UTF-8"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Station s = new Station();
                s.id = o.optString("id", "s" + i);
                s.name = o.optString("name", "");
                s.category = o.optString("category", "music");
                s.url = o.optString("url", "");
                s.logo = o.optString("logo", null);
                s.resolve = o.optString("resolve", null);
                if (s.name.length() > 0 && s.url.length() > 0) out.add(s);
            }
        } catch (Exception e) {
            // leave list empty; UI shows a message
        }
        return out;
    }

    public static String categoryLabel(String cat) {
        if ("music".equals(cat)) return "موسيقى";
        if ("sha3by".equals(cat)) return "شعبي";
        if ("classics".equals(cat)) return "كلاسيكيات";
        if ("christian".equals(cat)) return "مسيحي";
        if ("sports".equals(cat)) return "رياضة";
        if ("news".equals(cat)) return "أخبار عربية";
        return cat;
    }

    public static int categoryColor(String cat) {
        if ("music".equals(cat)) return 0xFFE94560;
        if ("sha3by".equals(cat)) return 0xFFF5A623;
        if ("classics".equals(cat)) return 0xFF9B59B6;
        if ("christian".equals(cat)) return 0xFF3498DB;
        if ("sports".equals(cat)) return 0xFF1ABC9C;
        if ("news".equals(cat)) return 0xFFE67E22;
        return 0xFF7F8C9B;
    }
}
