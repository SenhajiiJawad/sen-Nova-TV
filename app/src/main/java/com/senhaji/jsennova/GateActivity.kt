package com.senhaji.jsennova

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore

class GateActivity : AppCompatActivity() {

    private val db by lazy { FirebaseFirestore.getInstance() }
    private lateinit var tvStatus: TextView
    private lateinit var etCode: EditText
    private lateinit var btnVerify: Button
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gate)

        tvStatus = findViewById(R.id.tvGateStatus)
        etCode = findViewById(R.id.etCode8)
        btnVerify = findViewById(R.id.btnVerify)
        progress = findViewById(R.id.progressGate)

        val savedCode = getSharedPreferences("jsen_nova_prefs", MODE_PRIVATE)
            .getString("code8", "") ?: ""
        if (savedCode.length == 8) {
            etCode.setText(savedCode)
        }

        btnVerify.setOnClickListener { checkKillSwitchAndCode(etCode.text.toString().trim()) }

        if (intent.getBooleanExtra("force_code", false)) {
            checkKillSwitchOnly()
        } else if (savedCode.length == 8) {
            checkKillSwitchAndCode(savedCode)
        } else {
            checkKillSwitchOnly()
        }
    }

    private fun checkKillSwitchOnly() {
        progress.visibility = View.VISIBLE
        db.collection("public_data").document("settings").get()
            .addOnSuccessListener { doc ->
                progress.visibility = View.GONE
                val enabled = doc.getBoolean("appEnabled") ?: true
                if (!enabled) {
                    val msg = doc.getString("maintenanceMessage")
                        ?: getString(R.string.app_disabled_default)
                    lockApp(msg)
                }
            }
            .addOnFailureListener {
                progress.visibility = View.GONE
            }
    }

    private fun checkKillSwitchAndCode(code: String) {
        if (code.length != 8 || !code.all { it.isDigit() }) {
            tvStatus.text = getString(R.string.invalid_code_len)
            return
        }
        progress.visibility = View.VISIBLE
        btnVerify.isEnabled = false

        db.collection("public_data").document("settings").get()
            .addOnSuccessListener { settingsDoc ->
                val enabled = settingsDoc.getBoolean("appEnabled") ?: true
                if (!enabled) {
                    val msg = settingsDoc.getString("maintenanceMessage")
                        ?: getString(R.string.app_disabled_default)
                    lockApp(msg)
                    return@addOnSuccessListener
                }
                verifyCodeInFirestore(code)
            }
            .addOnFailureListener {
                verifyCodeInFirestore(code)
            }
    }

    private fun verifyCodeInFirestore(code: String) {
        db.collection("keys").document(code).get()
            .addOnSuccessListener { doc ->
                progress.visibility = View.GONE
                btnVerify.isEnabled = true

                if (!doc.exists() || doc.getBoolean("active") != true) {
                    tvStatus.text = getString(R.string.code_not_found)
                    return@addOnSuccessListener
                }
                val exp = doc.getTimestamp("expiresAt")
                if (exp != null && exp.toDate().before(Timestamp.now().toDate())) {
                    tvStatus.text = getString(R.string.code_expired)
                    return@addOnSuccessListener
                }

                val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: ""
                val boundDevice = doc.getString("deviceId") ?: ""
                if (boundDevice.isNotEmpty() && boundDevice != deviceId) {
                    tvStatus.text = "هذا الكود مربوط بجهاز آخر."
                    return@addOnSuccessListener
                }
                if (boundDevice.isEmpty() && deviceId.isNotEmpty()) {
                    doc.reference.update("deviceId", deviceId)
                }

                getSharedPreferences("jsen_nova_prefs", MODE_PRIVATE)
                    .edit().putString("code8", code).apply()

                startActivity(Intent(this, TvHomeActivity::class.java))
                finish()
            }
            .addOnFailureListener { e ->
                progress.visibility = View.GONE
                btnVerify.isEnabled = true
                tvStatus.text = e.localizedMessage ?: "تعذر التحقق من الكود"
            }
    }

    private fun lockApp(message: String) {
        progress.visibility = View.GONE
        tvStatus.text = message
        etCode.isEnabled = false
        btnVerify.isEnabled = false
    }
}
