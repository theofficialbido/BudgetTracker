package app.budgetsync.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A bank SMS or Telda notification waiting for the user: spending to name and categorise, incoming money ([incoming]) to
 * confirm as income, a move between your own accounts ([KIND_TRANSFER]) or a reversal that may undo a saved expense
 * ([KIND_REVERSAL]). A reversal that took back an item still waiting is stored already dismissed, so the same message is
 * never handled twice. The message text itself is not stored, only a hash of it.
 * [KIND_MISSING] is not a message but money missing from the app: the bank said an account holds less than the app expected,
 * so an expense was probably never entered. Its [amount] is the gap and [bankBalance] what the bank said.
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
    /** The account the message is about (from its card number or sender, as set in Settings). For a transfer, where it left. */
    val account: String? = null,
    /** For a transfer, where the money arrived. For a normal card with [matchedExpenseId], the other account of the transfer. */
    val toAccount: String? = null,
    /**
     * A saved entry this card is about. For a reversal, the expense it may undo. For a normal card, the saved entry that is
     * the other half of a transfer between your own accounts.
     */
    val matchedExpenseId: String? = null,
    /** For [KIND_MISSING], the balance the bank reported for [account]. */
    val bankBalance: Double? = null,
    /**
     * The last digits of the card or account number the message named ("card ending 1234", "**1234"), empty when it named
     * none. A number linked to an account in Settings decides the account; confirming an item links an unlinked number.
     */
    @ColumnInfo(defaultValue = "''") val cardRef: String = "",
) {
    val isReversal get() = kind == KIND_REVERSAL
    val isTransfer get() = kind == KIND_TRANSFER
    val isMissing get() = kind == KIND_MISSING
    /**
     * A money app said money went out but not how much: the amount is 0 until the user types it in To review. Computed, not a
     * column (Room ignores a property with no backing field).
     */
    val needsAmount get() = amount <= 0.0 && !isReversal && !isMissing

    companion object {
        const val PENDING = "PENDING"
        const val CONFIRMED = "CONFIRMED"
        const val DISMISSED = "DISMISSED"

        const val KIND_NORMAL = ""
        const val KIND_TRANSFER = "TRANSFER"
        const val KIND_REVERSAL = "REVERSAL"
        const val KIND_MISSING = "MISSING"

        /** The broadcast and the inbox record the same message a little apart; anything this close is one message. */
        const val SAME_MESSAGE_WINDOW_MS = 10 * 60 * 1000L
    }
}
