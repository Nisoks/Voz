package com.vozclone

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.text.InputType
import android.widget.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private lateinit var sample: File
    private lateinit var status: TextView
    private lateinit var recBtn: Button
    private var voiceId: String? = null
    private val http = OkHttpClient()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        sample = File(cacheDir, "minha_voz.m4a")
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        val key = EditText(this).apply { hint = "Chave da API de voz (ElevenLabs)"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        recBtn = Button(this).apply { text = "1) Gravar minha voz (fale ~1 minuto)" }
        val script = EditText(this).apply { hint = "2) Digite o roteiro"; minLines = 4; gravity = android.view.Gravity.TOP }
        val go = Button(this).apply { text = "3) Falar com a minha voz" }
        status = TextView(this).apply { text = "Pronto." }
        listOf(key, recBtn, script, go, status).forEach { root.addView(it) }
        setContentView(ScrollView(this).apply { addView(root) })

        recBtn.setOnClickListener {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return@setOnClickListener
            }
            if (recorder == null) startRec() else stopRec()
        }
        go.setOnClickListener {
            val k = key.text.toString().trim(); val t = script.text.toString().trim()
            if (k.isEmpty() || t.isEmpty() || !sample.exists()) { say("Falta a chave, o roteiro ou a gravação."); return@setOnClickListener }
            say("Gerando…")
            thread {
                try {
                    val id = voiceId ?: cloneVoice(k).also { voiceId = it }
                    val mp3 = speak(k, id, t)
                    runOnUiThread { play(mp3); say("Tocando.") }
                } catch (e: Exception) { say("Erro: ${e.message}") }
            }
        }
    }

    private fun startRec() {
        recorder = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(44100); setAudioEncodingBitRate(128000)
            setOutputFile(sample.absolutePath); prepare(); start()
        }
        recBtn.text = "Parar gravação"; say("Gravando… fale à vontade.")
    }

    private fun stopRec() {
        recorder?.apply { stop(); release() }; recorder = null; voiceId = null
        recBtn.text = "1) Gravar minha voz (fale ~1 minuto)"; say("Voz gravada.")
    }

    private fun cloneVoice(key: String): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("name", "Minha voz")
            .addFormDataPart("files", "voz.m4a", sample.asRequestBody("audio/mp4".toMediaType())).build()
        val req = Request.Builder().url("https://api.elevenlabs.io/v1/voices/add").header("xi-api-key", key).post(body).build()
        http.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("clonagem falhou (${r.code})")
            return JSONObject(s).getString("voice_id")
        }
    }

    private fun speak(key: String, id: String, text: String): File {
        val json = JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2").toString()
        val req = Request.Builder().url("https://api.elevenlabs.io/v1/text-to-speech/$id")
            .header("xi-api-key", key).post(json.toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("fala falhou (${r.code})")
            val out = File(cacheDir, "fala.mp3"); out.writeBytes(r.body!!.bytes()); return out
        }
    }

    private fun play(f: File) {
        player?.release()
        player = MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() }
    }

    private fun say(s: String) = runOnUiThread { status.text = s }
}
