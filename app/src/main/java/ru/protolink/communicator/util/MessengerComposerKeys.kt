package ru.protolink.communicator.util

/**
 * Messenger composer Enter routing: bare Enter sends; Shift+Enter keeps newline.
 * Matches web messenger-app-view and Win MessengerComposerKeys (hardware / physical keyboard).
 * Soft IME: do not force ImeAction.Send on a multiline field — use the Send button.
 */
object MessengerComposerKeys {
    /**
     * Bare Enter should send (and consume the KeyEvent so the field does not insert `\n`).
     * Shift+Enter must not send. Caller maps Compose Key.Enter / Key.NumPadEnter → isEnterKey.
     */
    fun shouldSendOnEnter(isEnterKey: Boolean, shiftDown: Boolean): Boolean =
        isEnterKey && !shiftDown
}
