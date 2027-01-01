package com.shadowflow.app.data.model

data class UndoRecord(
    val packageName: String,
    val previousText: String,
    val insertedText: String,
    val insertStart: Int,
    val insertEnd: Int,
    val usedClipboardPaste: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)
