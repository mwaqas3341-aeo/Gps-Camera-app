package pk.waqas.gpscamera

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.activity.ComponentActivity
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.*

class MapActivity : ComponentActivity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.userAgentString = settings.userAgentString + " GpsCamera/" + packageName
            webViewClient = object : WebViewClient() {
                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    catch (e: Exception) { Toast.makeText(this@MapActivity, "No app can open this", Toast.LENGTH_SHORT).show() }
                    return true
                }
            }
        }
        val dates = Spinner(this).apply {
            adapter = ArrayAdapter(this@MapActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("All photos", "Today", "Last 7 days", "Last 30 days"))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) =
                    draw(listOf(-1, 0, 6, 29)[position])
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(pageColor())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(dates)
            addView(web, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        })
    }

    private fun draw(days: Int) {
        val since = if (days < 0) "" else SimpleDateFormat("yyyyMMdd", Locale.US)
            .format(Date(System.currentTimeMillis() - days * 86_400_000L))
        val pins = JSONArray()
        Records.load(this).values.filter { it.lat != null && it.lon != null && it.id.drop(3).take(8) >= since }.forEach {
            pins.put(JSONArray().put(it.lat).put(it.lon).put(listOf(it.id, it.school, "Accuracy ${it.accuracy} m")
                .filter { t -> t.isNotEmpty() }.joinToString("\n")))
        }
        val html = """<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css">
<style>html,body,#m{height:100%;margin:0}p{white-space:pre-line}</style><div id="m">Map needs internet.</div>
<script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js"></script>
<script>
var m=document.getElementById('m');m.textContent='';
var map=L.map(m).setView([30.4,69.3],5),pins=$pins,all=[];
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,
attribution:'&copy; OpenStreetMap contributors'}).addTo(map);
pins.forEach(function(s){var box=document.createElement('div'),p=document.createElement('p'),a=document.createElement('a');
p.textContent=s[2];a.textContent='Open in map app';a.href='geo:'+s[0]+','+s[1]+'?q='+s[0]+','+s[1];
box.appendChild(p);box.appendChild(a);L.circleMarker([s[0],s[1]],{radius:9,color:'#FF8A00',fillOpacity:.8}).addTo(map).bindPopup(box);
all.push([s[0],s[1]]);});
if(all.length)map.fitBounds(all,{maxZoom:17,padding:[30,30]});
</script>"""
        web.loadDataWithBaseURL("https://github.com/mwaqas3341-aeo/Gps-Camera-app/", html, "text/html", "utf-8", null)
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
