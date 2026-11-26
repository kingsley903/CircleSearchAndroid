package com.example.circlesearch

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

class VisualSearchDispatcher(private val context: Context) {
    private val client=OkHttpClient.Builder().connectTimeout(20,TimeUnit.SECONDS)
        .readTimeout(60,TimeUnit.SECONDS).build()

    fun dispatch(bitmap: Bitmap) {
        if (AppConfig.mode(context)==AppConfig.MODE_AI) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val answer=analyze(bitmap)
                    withContext(Dispatchers.Main) { showResult(answer) }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { showResult("Vision request failed: ${e.message}") }
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
        } else {
            try {
                val uri=saveCrop(bitmap)
                val send=Intent(Intent.ACTION_SEND).apply {
                    type="image/jpeg"
                    putExtra(Intent.EXTRA_STREAM,uri)
                    clipData=ClipData.newUri(context.contentResolver,"Selected screen region",uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(Intent(send).setPackage("com.google.android.googlequicksearchbox"))
                } catch (_: Exception) {
                    context.startActivity(Intent.createChooser(send,"Visual search with")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } catch (e: Exception) {
                ActivityStatus.log("Could not share crop: ${e.message}")
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    private fun saveCrop(bitmap: Bitmap): Uri {
        val dir=File(context.cacheDir,"shared_crops")
        if (!dir.exists() && !dir.mkdirs()) error("Cannot create crop cache.")
        val file=File(dir,"crop.jpg")
        file.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.JPEG,92,it)) error("JPEG encoding failed.") }
        return FileProvider.getUriForFile(context,"${context.packageName}.fileprovider",file)
    }

    private suspend fun analyze(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val key=AppConfig.apiKey(context)
        require(key.isNotBlank()) { "API key is missing." }
        val endpoint=AppConfig.baseUrl(context)
        require(endpoint.startsWith("https://")) { "Vision endpoint must use HTTPS." }
        val bytes=ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG,88,bytes)
        val encoded=android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP)
        val content=JSONArray()
            .put(JSONObject().put("type","text").put("text",
                "Identify, explain, or translate what is shown in this cropped screen region concisely."))
            .put(JSONObject().put("type","image_url").put("image_url",
                JSONObject().put("url","data:image/jpeg;base64,$encoded")))
        val messages=JSONArray().put(JSONObject().put("role","user").put("content",content))
        val payload=JSONObject().put("model",AppConfig.model(context))
            .put("messages",messages).put("max_tokens",500)
        val request=Request.Builder().url(endpoint).header("Authorization","Bearer $key")
            .header("Content-Type","application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            val body=response.body?.string().orEmpty()
            if (!response.isSuccessful) error("HTTP ${response.code}: ${body.take(300)}")
            JSONObject(body).optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content")?.trim()
                ?.takeIf { it.isNotBlank() } ?: error("Empty vision response.")
        }
    }

    private fun showResult(result: String) {
        val wm=context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val root=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(18),dp(16),dp(18),dp(14))
            setBackgroundColor(0xFF17232D.toInt()); elevation=dp(12).toFloat()
        }
        val title=TextView(context).apply {
            text="Circle Search · AI Vision"; textSize=17f; setTextColor(0xFF70E7FF.toInt())
        }
        val text=TextView(context).apply {
            this.text=result; textSize=15f; setTextColor(-1); setPadding(0,dp(12),0,dp(12))
        }
        val scroll=ScrollView(context).apply { addView(text) }
        val row=LinearLayout(context).apply { gravity=Gravity.END }
        val copy=Button(context).apply {
            this.text="Copy Text"
            setOnClickListener {
                val cb=context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("Circle Search result",text.text))
                Toast.makeText(context,"Copied",Toast.LENGTH_SHORT).show()
            }
        }
        val close=Button(context).apply {
            this.text="Close"; setOnClickListener { try { wm.removeView(root) } catch (_: Exception) {} }
        }
        row.addView(copy); row.addView(close)
        root.addView(title); root.addView(scroll,LinearLayout.LayoutParams(-1,dp(180))); root.addView(row)
        val params=WindowManager.LayoutParams(-1,WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.BOTTOM; x=dp(12); y=dp(18)
        }
        try { wm.addView(root,params) } catch (e: Exception) { ActivityStatus.log("AI result overlay failed: ${e.message}") }
    }

    private fun dp(v: Int)=(v*context.resources.displayMetrics.density).toInt()
}
