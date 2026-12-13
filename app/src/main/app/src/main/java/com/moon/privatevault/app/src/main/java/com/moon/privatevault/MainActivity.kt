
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
        return
    }

    files.forEachIndexed { index, file ->
        val type = if (file.name.contains("_VIDEO")) "VIDEO" else "PHOTO"

        val item = addText(
            "🔒  $type ${index + 1}\nTap to open",
            16f,
            white
        )

        item.setOnClickListener {
            showMedia(file)
        }

        root.addView(item)

        addButton("DELETE $type ${index + 1}") {
            file.delete()
            toast("File deleted")
            showVault()
        }
    }
}

private fun decryptFile(file: File): File {
    val key = vaultKey ?: throw Exception("Vault is locked")

    val encrypted = file.readBytes()
    if (encrypted.size < 28) throw Exception("Invalid file")

    val iv = encrypted.copyOfRange(0, 12)
    val ciphertext = encrypted.copyOfRange(12, encrypted.size)

    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(
        Cipher.DECRYPT_MODE,
        SecretKeySpec(key, "AES"),
        GCMParameterSpec(128, iv)
    )

    val decrypted = cipher.doFinal(ciphertext)

    val extension = if (file.name.contains("_VIDEO")) ".mp4" else ".jpg"
    val output = File(cacheDir, "moon_preview$extension")

    output.writeBytes(decrypted)
    return output
}

private fun showMedia(file: File) {
    try {
        val preview = decryptFile(file)
        setupScreen()

        addButton("← BACK TO VAULT") {
            preview.delete()
            showVault()
        }

        if (file.name.contains("_VIDEO")) {
            val player = VideoView(this)

            root.addView(
                player,
                LinearLayout.LayoutParams(-1, 400)
            )

            player.setVideoPath(preview.absolutePath)
            player.setOnPreparedListener {
                it.isLooping = true
                player.start()
            }

        } else {
            val image = ImageView(this)

            image.setImageBitmap(
                android.graphics.BitmapFactory.decodeFile(
                    preview.absolutePath
                )
            )

            image.adjustViewBounds = true
            image.scaleType = ImageView.ScaleType.FIT_CENTER

            root.addView(
                image,
                LinearLayout.LayoutParams(-1, 0, 1f)
            )
        }

    } catch (e: Exception) {
        toast("Unable to open media: ${e.message}")
    }
}
