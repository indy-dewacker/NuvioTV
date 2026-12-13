package com.nuvio.tv.core.server

import android.content.Context
import android.content.res.Configuration
import com.google.gson.Gson
import com.nuvio.tv.R
import java.util.Locale

internal object AniListConnectWebPage {

    fun html(rawContext: Context?, authorizeUrl: String): String {
        val context = rawContext?.let { base ->
            val tag = base.getSharedPreferences("app_locale", Context.MODE_PRIVATE)
                .getString("locale_tag", null)
            if (!tag.isNullOrEmpty()) {
                val config = Configuration(base.resources.configuration)
                config.setLocale(Locale.forLanguageTag(tag))
                base.createConfigurationContext(config)
            } else base
        }

        val appName = context?.getString(R.string.app_name) ?: "NuvioTV"
        val title = context?.getString(R.string.anilist_connect_title) ?: "Connect AniList"
        val stepOpen = context?.getString(R.string.anilist_connect_web_step_open)
            ?: "1. Open AniList, sign in and approve NuvioTV."
        val stepPaste = context?.getString(R.string.anilist_connect_web_step_paste)
            ?: "2. Copy the token AniList shows and paste it below."
        val openAction = context?.getString(R.string.anilist_connect_web_open) ?: "Open AniList"
        val tokenLabel = context?.getString(R.string.anilist_connect_web_token_label) ?: "AniList token"
        val connectAction = context?.getString(R.string.anilist_connect_web_submit) ?: "Connect"
        val errorEmpty = context?.getString(R.string.anilist_connect_error_empty)
            ?: "Paste the token from AniList first."
        val errorConnection = context?.getString(R.string.anilist_connect_web_error_connection)
            ?: "Could not reach the TV. Check that it is still showing the QR code."
        val connecting = context?.getString(R.string.tracking_status_connecting) ?: "Connecting"

        // Strings reach the script as JSON, so quotes in a translation cannot break it.
        val texts = Gson().toJson(
            mapOf(
                "empty" to errorEmpty,
                "connection" to errorConnection,
                "connecting" to connecting
            )
        )

        return """
<!DOCTYPE html>
<html ${WebPageDirection.htmlAttributes(rawContext)}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>${appName.html()} - ${title.html()}</title>
<style>
*{box-sizing:border-box;margin:0;padding:0;-webkit-tap-highlight-color:transparent}
body{font-family:'Inter',-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;
background:#000;color:#fff;display:flex;justify-content:center;
align-items:center;min-height:100vh;padding:16px}
.card{max-width:560px;width:100%;padding:32px 0}
h1{font-size:20px;font-weight:600;margin-bottom:16px;color:#fff}
.step{font-size:14px;color:rgba(255,255,255,0.6);margin-bottom:12px}
label{display:block;font-size:0.75rem;font-weight:500;color:rgba(255,255,255,0.35);
letter-spacing:0.1em;text-transform:uppercase;margin:20px 0 6px}
textarea{width:100%;min-height:120px;padding:12px 1rem;border-radius:16px;
border:1px solid rgba(255,255,255,0.14);background:transparent;color:#fff;
font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:0.82rem;
line-height:1.5;resize:vertical;outline:none;word-break:break-all}
textarea:focus{border-color:rgba(255,255,255,0.42)}
.btn{display:block;width:100%;text-align:center;text-decoration:none;padding:0.875rem 1.3rem;
border:1px solid rgba(255,255,255,0.2);border-radius:100px;background:transparent;color:#fff;
font-family:inherit;font-size:0.875rem;font-weight:500;cursor:pointer;margin-top:12px}
.btn:hover{background:#fff;color:#000;border-color:#fff}
.status{margin-top:16px;font-size:14px;text-align:center;min-height:20px}
.status.ok{color:#4caf50}
.status.err{color:#ef5350}
</style>
</head>
<body>
<div class="card">
  <h1>${title.html()}</h1>
  <p class="step">${stepOpen.html()}</p>
  <a class="btn" id="open" href="${authorizeUrl.html()}" target="_blank" rel="noopener">${openAction.html()}</a>
  <p class="step" style="margin-top:20px">${stepPaste.html()}</p>
  <label for="token">${tokenLabel.html()}</label>
  <textarea id="token" spellcheck="false" autocomplete="off"></textarea>
  <button class="btn" id="submit" onclick="submitToken()">${connectAction.html()}</button>
  <div id="status" class="status"></div>
</div>
<script>
const T=$texts;
const s=document.getElementById('status');
function msg(t,ok){s.textContent=t;s.className='status '+(ok?'ok':'err')}
async function submitToken(){
  const token=document.getElementById('token').value.trim();
  if(!token){msg(T.empty,false);return}
  msg(T.connecting,true);
  try{
    const r=await fetch('/api/token',{method:'POST',headers:{'Content-Type':'application/json'},
      body:JSON.stringify({token:token})});
    const d=await r.json();
    if(r.ok){msg(d.message,true)}else{msg(d.error||T.connection,false)}
  }catch(e){msg(T.connection,false)}
}
</script>
${WebPageDirection.AUTO_DIRECTION_SCRIPT}
</body>
</html>
""".trimIndent()
    }

    private fun String.html(): String =
        replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
