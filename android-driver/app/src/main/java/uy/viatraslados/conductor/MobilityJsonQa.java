package uy.viatraslados.conductor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** JSON codec only; deliberately does not own an HTTP client or URL. */
final class MobilityJsonQa {
    interface Wire {
        WireResponse request(String method, String path, String json) throws Exception;
    }
    static final class WireResponse {
        final int status;
        final String json;
        WireResponse(int status,String json) { this.status=status; this.json=json; }
    }
    static MobilityRepositoryQa.Transport transport(Wire wire) {
        java.util.Objects.requireNonNull(wire);
        return (method,path,body)->{
            WireResponse response=wire.request(method,path,body==null?null:encode(body));
            if (response==null) return null;
            return new MobilityRepositoryQa.Response(response.status,
                response.status==200 && response.json!=null ? decode(response.json) : null);
        };
    }
    static Object decode(String json) throws JSONException {
        Object value = new org.json.JSONTokener(json).nextValue();
        return unpack(value);
    }
    static String encode(Map<String,Object> body) throws JSONException {
        return object(body).toString();
    }
    private static Object unpack(Object value) throws JSONException {
        if (value==null || value==JSONObject.NULL) return null;
        if (value instanceof JSONObject) {
            JSONObject json=(JSONObject)value;
            Map<String,Object> result=new LinkedHashMap<>();
            java.util.Iterator<String> keys=json.keys();
            while(keys.hasNext()) { String key=keys.next(); result.put(key,unpack(json.get(key))); }
            return result;
        }
        if (value instanceof JSONArray) {
            JSONArray json=(JSONArray)value;
            java.util.List<Object> result=new ArrayList<>();
            for(int i=0;i<json.length();i++) result.add(unpack(json.get(i)));
            return result;
        }
        if (value instanceof String || value instanceof Number || value instanceof Boolean) return value;
        throw new JSONException("Unsupported JSON value");
    }
    private static JSONObject object(Map<String,Object> body) throws JSONException {
        JSONObject json=new JSONObject();
        for (Map.Entry<String,Object> entry:body.entrySet()) json.put(entry.getKey(),entry.getValue()==null?JSONObject.NULL:entry.getValue());
        return json;
    }
}
