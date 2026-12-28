package com.senhaji.jsennova

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore

class GateActivity : AppCompatActivity() {

    private lateinit var etActivationCode: EditText
    private lateinit var btnActivate: Button
    private lateinit var progressGate: ProgressBar
    private lateinit var tvGateStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gate)

        etActivationCode = findViewById(R.id.etActivationCode)
        btnActivate = findViewById(R.id.btnActivate)
        progressGate = findViewById(R.id.progressGate)
        tvGateStatus = findViewById(R.id.tvGateStatus)

        val prefs = getSharedPreferences("jsen_nova_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("activated", false)) {
            openHome()
            return
        }

        btnActivate.setOnClickListener {
            val code = etActivationCode.text.toString().trim()
            if (code.length < 4) {
                tvGateStatus.text = "أدخل كود التفعيل أولاً"
                return@setOnClickListener
            }

            setLoading(true)
            FirebaseFirestore.getInstance()
                .collection("activation_codes")
                .document(code)
                .get()
                .addOnSuccessListener { doc ->
                    setLoading(false)
                    if (doc.exists() && doc.getBoolean("active") != false) {
                        prefs.edit()
                            .putBoolean("activated", true)
                            .putString("activation_code", code)
                            .apply()
                        openHome()
                    } else {
                        tvGateStatus.text = "كود التفعيل غير صالح أو منتهي"
                    }
                }
                .addOnFailureListener { e ->
                    setLoading(false)
                    tvGateStatus.text = e.localizedMessage ?: "تعذر التحقق من الكود"
                }
        }
    }

    private fun setLoading(loading: Boolean) {
        progressGate.visibility = if (loading) View.VISIBLE else View.GONE
        btnActivate.isEnabled = !loading
        etActivationCode.isEnabled = !loading
    }

    private fun openHome() {
        startActivity(Intent(this, TvHomeActivity::class.java))
        finish()
    }
}
