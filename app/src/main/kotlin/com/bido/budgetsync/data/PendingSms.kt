package com.bido.budgetsync.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A bank SMS or Telda notification waiting for the user: spending to name and categorise, incoming money ([incoming]) to
 * confirm as income, a move between your own accounts ([KIND_TRANSFER]) or a reversal that may undo a saved expense
 * ([KIND_REVERSAL]). A reversal that took back an item still waiting is stored already dismissed, so the same message is
 * never handled twice. The message text itself is not stored, only a hash of it.
 */
@Entity(tableName = "pending_sms")
data class PendingSms(
    @PrimaryKey val key: String,       // sender|timestamp|hash
    val sender: String,
    val amount: Double,
    val merchant: String,
    val receivedAt: Long,
    val status: String = PENDING,
    /** Hash of the message text: the same message seen twice (broadcast, then inbox scan) is recognised by sender, hash and time. */
    @ColumnInfo(defaultValue = "0") val bodyHash: Int = 0,
    /** Money that came in. It is saved as Income, never as an expense. */
    @ColumnInfo(defaultValue = "0") val incoming: Boolean = false,
    /** An instant (IPN / InstaPay) transfer. */
    @ColumnInfo(defaultValue = "0") val ipn: Boolean = false,
    /** Money this account sent to someone ("you sent", "transfer to"): maybe one half of a move between your own accounts. */
    @ColumnInfo(defaultValue = "0") val sent: Boolean = false,
    /** What the card in To review offers: [KIND_NORMAL] (spending or income), [KIND_TRANSFER] or [KIND_REVERSAL]. */
    @ColumnInfo(defaultValue = "''") val kind: String = KIND_NORMAL,
    /** The account the message is about (the sender's account from Settings, or Telda). For a transfer, where it left. */
    val account: String? = null,
    /** For a transfer, where the money arrived. For a normal card with [matchedExpenseId], the other account of the transfer. */
    val toAccount: String? = null,
    /**
     * A saved entry this card is about. For a reversal, the expense it may undo. For a normal card, the saved entry that is
     * the other half of a transfer between your own accounts.
     */
    val matchedExpenseId: String? = null,
) {
    val isReversal get() = kind == KIND_REVERSAL
    val isTransfer get() = kind == KIND_TRANSFER

    companion object {
        const val PENDING = "PENDING"
        const val CONFIRMED = "CONFIRMED"
        const val DISMISSED = "DISMISSED"

        const val KIND_NORMAL = ""
        const val KIND_TRANSFER = "TRANSFER"
        const val KIND_REVERSAL = "REVERSAL"

        /** The broadcast and the inbox record the same message a little apart; anything this close is one message. */
        const val SAME_MESSAGE_WINDOW_MS = 10 * 60 * 1000L
    }
}
