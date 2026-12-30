package app.aerie.qian

import android.content.Context
import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.domain.usecase.AuthUseCase
import app.aerie.qian.domain.usecase.MediaMessageUseCase
import app.aerie.qian.domain.usecase.MessageUseCase
import app.aerie.qian.domain.usecase.PairUseCase
import app.aerie.qian.domain.usecase.RecoveryUseCase

class AppContainer(context: Context) {
    val prefs = Preferences(context)
    val vault = KeyStoreVault(context)
    val store = EnvelopeStore(context)
    val outbox = Outbox(context)
    val mediaStore = MediaStore(context)
    val client = AerieClient(prefs)
    val auth = AuthUseCase(prefs, client, vault)
    val pair = PairUseCase(prefs, client, vault)
    val recovery = RecoveryUseCase(prefs, client, vault)
    val message = MessageUseCase(prefs, client, vault, store, outbox)
    val media = MediaMessageUseCase(context, prefs, client, vault, store, outbox, mediaStore)

    init {
        Bip39Words.load(context)
    }
}
