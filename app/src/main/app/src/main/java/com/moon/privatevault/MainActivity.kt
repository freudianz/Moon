
package com.moon.privatevault

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.*
import android.util.Base64
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec
import java.security.SecureRandom
import java.security.MessageDigest

class MainActivity : Activity() {

    private val prefs by lazy {
        getSharedPreferences("moon_settings", MODE_PRIVATE)
    }

    private var vaultKey: ByteArray? = null
    private lateinit var root: LinearLayout
    private val purple = Color.rgb(174, 140, 255)
    private val bg = Color.rgb(15, 14, 24)
    private val white = Color.WHITE

    private val vaultDir by lazy {
        File(filesDir, "moon_vault").apply { mkdirs() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        showLockScreen()
    }

    private fun setupScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 32, 28, 32)
            setBackgroundColor(bg)
        }

        setContentView(root)
    }

    private fun addText(
        text: String,
        size: Float,
        color: Int
    ): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(8, 12, 8, 12)
        }
    }

    private fun addButton(
        text: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                    Color.rgb(91, 65, 145)
                )
            )
            setOnClickListener { action() }
        }

        root.addView(
            button,
            LinearLayout.LayoutParams(
                -1, -2
            ).apply {
                setMargins(0, 10, 0, 10)
            }
        )
    }

    private fun passwordField(hint: String): EditText {
        return EditText(this).apply {
            this.hint = hint
            setHintTextColor(Color.GRAY)
            setTextColor(white)
            textSize = 16f
            inputType = 129
            setPadding(18, 12, 18, 12)
            setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(purple)
            )
        }
    }

    private fun showLockScreen() {
        setupScreen()

        root.addView(
            addText("☾", 64f, purple)
        )

        root.addView(
            addText("MOON", 32f, white)
        )

        root.addView(
            addText(
                "Your private world.",
                15f,
                Color.LTGRAY
            )
        )

        val first = passwordField("Enter password")
        root.addView(first)

        if (!prefs.contains("password_hash")) {

            val confirm = passwordField("Confirm password")
            root.addView(confirm)

            addButton("CREATE PASSWORD") {
                val p = first.text.toString()
                val c = confirm.text.toString()

                if (p.length < 6) {
                    toast("Password must be at least 6 characters")
                } else if (p != c) {
                    toast("Passwords do not match")
                } else {
                    createPassword(p)
                    toast("Moon password created!")
                    showVault()
                }
            }

        } else {

            addButton("UNLOCK MOON") {
                unlock(first.text.toString())
            }
        }
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(
            password.toCharArray(),
            salt,
            150000,
            512
        )

        return SecretKeyFactory
            .getInstance("PBKDF2WithHmacSHA1")
            .generateSecret(spec)
            .encoded.also {
                spec.clearPassword()
            }
    }

    private fun createPassword(password: String) {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)

        val derived = derive(password, salt)
        val verifier = derived.copyOfRange(0, 32)

        prefs.edit()
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("password_hash", Base64.encodeToString(verifier, Base64.NO_WRAP))
            .apply()

        vaultKey = derived.copyOfRange(32, 64)
    }

    private fun unlock(password: String) {
        try {
            val salt = Base64.decode(
                prefs.getString("salt", "")!!,
                Base64.NO_WRAP
            )

            val saved = Base64.decode(
                prefs.getString("password_hash", "")!!,
                Base64.NO_WRAP
            )

            val derived = derive(password, salt)
            val candidate = derived.copyOfRange(0, 32)

            if (MessageDigest.isEqual(saved, candidate)) {
                vaultKey = derived.copyOfRange(32, 64)
                showVault()
            } else {
                toast("Incorrect password!")
            }

        } catch (e: Exception) {
            toast("Unable to unlock Moon")
        }
    }

    private fun showVault() {
        setupScreen()

        root.addView(addText("☾", 52f, purple))
        root.addView(addText("MOON", 30f, white))
        root.addView(
            addText("Your private gallery", 16f, Color.LTGRAY)
        )

        addButton("＋  ADD PHOTOS") {
            openPicker("image/*")
        }

        addButton("＋  ADD VIDEOS") {
            openPicker("video/*")
        }

        root.addView(
            addText("YOUR PRIVATE FILES", 18f, purple)
        )

        refreshGallery()

        addButton("LOCK MOON") {
            vaultKey?.fill(0)
            vaultKey = null
            showLockScreen()
        }
    }

    private fun openPicker(type: String) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            this.type = type
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        startActivityForResult(intent, 100)
    }

    @Deprecated("Legacy Android picker callback")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 100 && resultCode == RESULT_OK) {
            data?.data?.let { encryptAndSave(it) }
        }
    }

    private fun encryptAndSave(uri: Uri) {
        try {
            val key = vaultKey ?: return

            val mime = contentResolver.getType(uri) ?: ""
            val kind = if (mime.startsWith("video/")) "VIDEO" else "PHOTO"

            val iv = ByteArray(12)
            SecureRandom().nextBytes(iv)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, iv)
            )

            val outputFile = File(
                vaultDir,
                "${System.currentTimeMillis()}_${kind}.moon"
            )

            contentResolver.openInputStream(uri).use { input ->
                if (input == null) throw Exception("Cannot read file")

                FileOutputStream(outputFile).use { file ->
                    file.write(iv)

                    CipherOutputStream(file, cipher).use { encrypted ->
                        input.copyTo(encrypted)
                    }
                }
            }

            toast("$kind encrypted and saved!")
            showVault()

        } catch (e: Exception) {
            toast("Import failed: ${e.message}")
        }
    }

    private fun refreshGallery() {
        val files = vaultDir.listFiles()?.sortedByDescending {
            it.lastModified()
        } ?: emptyList()

        if (files.isEmpty()) {
            root.addView(
                addText(
                    "Your vault is empty.\nAdd your first photo or video!",
                    14f,
                    Color.LTGRAY
                )
            )
        } else {
            files.forEachIndexed { index, file ->
                val type = if (file.name.contains("_VIDEO")) {
                    "VIDEO"
                } else {
                    "PHOTO"
                }

                root.addView(
                    addText(
                        "🔒  $type ${index + 1}",
                        15f,
                        white
                    )
                )
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
