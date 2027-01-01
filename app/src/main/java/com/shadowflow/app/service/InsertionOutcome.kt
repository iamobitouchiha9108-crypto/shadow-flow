package com.shadowflow.app.service

import com.shadowflow.app.data.model.UndoRecord

sealed class InsertionOutcome {
    data class Inserted(val undoRecord: UndoRecord, val appLabel: String) : InsertionOutcome()
    data object PasswordFieldBlocked : InsertionOutcome()
    data class Failed(val reason: String) : InsertionOutcome()
}
