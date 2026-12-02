package com.example.livestickermaker.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.livestickermaker.AppViewModel
import com.example.livestickermaker.EditorState
import com.example.livestickermaker.Paywall
import com.example.livestickermaker.Screen
import com.example.livestickermaker.ads.AdsManager
import com.example.livestickermaker.ads.BannerAd
import com.example.livestickermaker.sticker.StickerMaker
import com.example.livestickermaker.store.Purchases
import com.example.livestickermaker.store.UsageLimit
import com.example.livestickermaker.store.UsageToday
import com.example.livestickermaker.whatsapp.StickerPack
import com.example.livestickermaker.whatsapp.WhatsApp
import java.io.File

private val EMOJIS = listOf("😀", "😂", "😍", "😎", "🥳", "😢", "😡", "👍", "❤️", "🔥")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: AppViewModel) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val packs by vm.packs.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val paywall by vm.paywall.collectAsStateWithLifecycle()
    val privacyRequired by AdsManager.privacyOptionsRequired.collectAsStateWithLifecycle()
    val hasUnlimited by Purchases.hasUnlimited.collectAsStateWithLifecycle()
    val price by Purchases.price.collectAsStateWithLifecycle()
    val usage by UsageLimit.today.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.messageShown()
        }
    }

    val whatsAppLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.onWhatsAppResult(it.resultCode, it.data?.getStringExtra("validation_error"))
    }
    val sendToWhatsApp: (StickerPack) -> Unit = { pack ->
        val intent = WhatsApp.addPackIntent(context, pack)
        if (intent == null) {
            vm.show("WhatsApp isn't installed on this phone.")
        } else {
            try {
                whatsAppLauncher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                vm.show("Please update WhatsApp, then try again.")
            }
        }
    }

    BackHandler(enabled = screen !is Screen.Home && screen !is Screen.Working) { vm.back() }

    val title = when (val s = screen) {
        is Screen.Pack -> vm.pack(s.packId)?.name ?: "Sticker Pack"
        is Screen.Edit -> "Choose the moment"
        is Screen.Working -> "Making your sticker"
        is Screen.Result -> "Your new sticker"
        Screen.Home -> "Live Sticker Maker"
    }
    val showsBanner = screen is Screen.Home || screen is Screen.Pack || screen is Screen.Edit

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    if (screen !is Screen.Home && screen !is Screen.Working) {
                        TextButton(onClick = vm::back) { Text("‹ Back") }
                    }
                },
                actions = {
                    if (privacyRequired && activity != null) {
                        TextButton(onClick = { AdsManager.showPrivacyOptions(activity) }) { Text("Ad choices") }
                    }
                },
            )
        },
        bottomBar = { if (showsBanner) BannerAd() },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val s = screen) {
                Screen.Home -> HomeScreen(
                    packs = packs, usage = usage, hasUnlimited = hasUnlimited, price = price,
                    onOpen = vm::openPack, onNewPack = vm::createPack,
                    onGetUnlimited = vm::showGetUnlimited, onRestore = vm::restorePurchase,
                )
                is Screen.Pack -> vm.pack(s.packId)?.let { pack ->
                    PackScreen(
                        pack = pack, usage = usage, hasUnlimited = hasUnlimited,
                        onPicked = { vm.startSticker(pack.id, it) },
                        onSendToWhatsApp = { sendToWhatsApp(pack) },
                        onRename = { vm.renamePack(pack.id, it) },
                        onDeleteSticker = { vm.deleteSticker(pack.id, it) },
                        onDeletePack = { vm.deletePack(pack.id) },
                    )
                }
                is Screen.Edit -> EditScreen(vm, onMake = { activity?.let(vm::onMakeStickerTapped) })
                is Screen.Working -> WorkingScreen(s)
                is Screen.Result -> vm.pack(s.packId)?.let { pack ->
                    ResultScreen(
                        file = s.stickerFile, pack = pack,
                        onSendToWhatsApp = { sendToWhatsApp(pack) },
                        onDone = { vm.openPack(pack.id) },
                    )
                }
            }
        }
    }

    paywall?.let { kind ->
        PaywallDialog(
            kind = kind,
            price = price,
            onGetUnlimited = { activity?.let(vm::onGetUnlimited) },
            onWatchAd = { activity?.let(vm::onWatchAd) },
            onLater = vm::dismissPaywall,
        )
    }
}

// Home: the list of sticker packs

@Composable
private fun HomeScreen(
    packs: List<StickerPack>,
    usage: UsageToday,
    hasUnlimited: Boolean,
    price: String,
    onOpen: (String) -> Unit,
    onNewPack: () -> Unit,
    onGetUnlimited: () -> Unit,
    onRestore: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Turn videos and GIFs into moving WhatsApp stickers.",
            style = MaterialTheme.typography.titleMedium,
        )
        UsageLine(usage, hasUnlimited)

        for (pack in packs) {
            Card(Modifier.fillMaxWidth().clickable { onOpen(pack.id) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val first = pack.stickers.firstOrNull()
                        val file = first?.let { com.example.livestickermaker.whatsapp.PackStore.file(pack.id, it.fileName) }
                        if (file != null) AnimatedSticker(file, Modifier.size(48.dp)) else Text("✨", fontSize = 24.sp)
                    }
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(pack.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${pack.stickers.size} of ${StickerPack.MAX_STICKERS} stickers",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Button(onClick = onNewPack, modifier = Modifier.fillMaxWidth()) {
            Text(if (packs.isEmpty()) "Start your first sticker pack" else "New sticker pack")
        }

        if (!hasUnlimited) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Unlimited", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Make stickers from GIFs, and as many stickers as you like every day. One-time $price.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onGetUnlimited) { Text("Get it") }
                        TextButton(onClick = onRestore) { Text("Restore purchase") }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageLine(usage: UsageToday, hasUnlimited: Boolean) {
    val text = when {
        hasUnlimited -> "Unlimited ✓"
        usage.unlockedByAd -> "Unlocked for the rest of today ✓"
        else -> "Free stickers left today: ${usage.freeLeft} of ${UsageLimit.FREE_PER_DAY}"
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
}

// One sticker pack

@Composable
private fun PackScreen(
    pack: StickerPack,
    usage: UsageToday,
    hasUnlimited: Boolean,
    onPicked: (android.net.Uri) -> Unit,
    onSendToWhatsApp: () -> Unit,
    onRename: (String) -> Unit,
    onDeleteSticker: (String) -> Unit,
    onDeletePack: () -> Unit,
) {
    val pickFromGallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(onPicked)
    }
    val pickFromFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onPicked)
    }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var stickerToDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingPack by rememberSaveable { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(96.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${pack.stickers.size} of ${StickerPack.MAX_STICKERS} stickers",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { renaming = true }) { Text("Rename") }
                }
                UsageLine(usage, hasUnlimited)
                if (pack.isFull) {
                    Text("This pack is full. Start a new pack for more stickers.")
                } else {
                    Button(
                        onClick = {
                            pickFromGallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Make a sticker from Photos") }
                    OutlinedButton(
                        onClick = { pickFromFiles.launch(arrayOf("video/*", "image/gif")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Make a sticker from Files") }
                    if (!hasUnlimited) {
                        Text(
                            "GIFs need Unlimited (one-time purchase). Videos are free.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    onClick = onSendToWhatsApp,
                    enabled = pack.canSendToWhatsApp,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add pack to WhatsApp") }
                if (!pack.canSendToWhatsApp) {
                    val needed = StickerPack.MIN_STICKERS - pack.stickers.size
                    Text(
                        "WhatsApp needs at least ${StickerPack.MIN_STICKERS} stickers in a pack. " +
                            "Make $needed more.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pack.stickers.isNotEmpty()) {
                    Text("Tap a sticker to remove it.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        items(pack.stickers, key = { it.fileName }) { sticker ->
            val file = com.example.livestickermaker.whatsapp.PackStore.file(pack.id, sticker.fileName)
            Box(
                Modifier.aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .clickable { stickerToDelete = sticker.fileName },
                contentAlignment = Alignment.Center,
            ) {
                if (file != null) AnimatedSticker(file, Modifier.fillMaxSize().padding(6.dp))
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            TextButton(onClick = { deletingPack = true }) { Text("Delete this pack") }
        }
    }

    if (renaming) {
        var name by rememberSaveable { mutableStateOf(pack.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename pack") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(128) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRename(name); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    stickerToDelete?.let { fileName ->
        AlertDialog(
            onDismissRequest = { stickerToDelete = null },
            title = { Text("Remove this sticker?") },
            confirmButton = {
                TextButton(onClick = { onDeleteSticker(fileName); stickerToDelete = null }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { stickerToDelete = null }) { Text("Keep") } },
        )
    }
    if (deletingPack) {
        AlertDialog(
            onDismissRequest = { deletingPack = false },
            title = { Text("Delete “${pack.name}”?") },
            text = { Text("All its stickers will be removed from this app.") },
            confirmButton = { TextButton(onClick = { deletingPack = false; onDeletePack() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deletingPack = false }) { Text("Cancel") } },
        )
    }
}

// Choosing which part of the clip to use

@Composable
private fun EditScreen(vm: AppViewModel, onMake: () -> Unit) {
    val e: EditorState by vm.editor.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(260.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val preview = e.preview
            if (preview != null) {
                Image(preview.asImageBitmap(), "Preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                CircularProgressIndicator()
            }
        }

        if (e.durationMs > 1_000) {
            Column {
                Text("Length: ${StickerMaker.seconds(e.lengthMs)} seconds", fontWeight = FontWeight.SemiBold)
                Slider(
                    value = e.lengthMs.toFloat(),
                    onValueChange = { vm.setLength(it.toLong()) },
                    valueRange = 1_000f..e.maxLengthMs.toFloat().coerceAtLeast(1_001f),
                )
            }
            if (e.latestStartMs > 0) {
                Column {
                    Text("Start at: ${StickerMaker.seconds(e.startMs)} seconds", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = e.startMs.toFloat(),
                        onValueChange = { vm.setStart(it.toLong()) },
                        valueRange = 0f..e.latestStartMs.toFloat(),
                    )
                }
            }
        } else {
            Text("This clip is ${StickerMaker.seconds(e.durationMs)} seconds long, so all of it will be used.")
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Remove background", fontWeight = FontWeight.SemiBold)
                Text(
                    "Cuts out the person, pet or object, like a real sticker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = e.removeBackground, onCheckedChange = vm::setRemoveBackground)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Emoji for this sticker", fontWeight = FontWeight.SemiBold)
            Text(
                "WhatsApp uses it when people search for stickers.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            EMOJIS.chunked(5).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { emoji ->
                        FilterChip(
                            selected = e.emoji == emoji,
                            onClick = { vm.setEmoji(emoji) },
                            label = { Text(emoji, fontSize = 20.sp) },
                        )
                    }
                }
            }
        }

        Button(onClick = onMake, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Make Sticker")
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun WorkingScreen(state: Screen.Working) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.progress < 0f) {
            CircularProgressIndicator()
        } else {
            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(16.dp))
        Text(state.message, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ResultScreen(file: File, pack: StickerPack, onSendToWhatsApp: () -> Unit, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedSticker(file, Modifier.fillMaxSize().padding(12.dp))
        }
        Text(
            "Added to “${pack.name}” (${pack.stickers.size} of ${StickerPack.MAX_STICKERS})",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (pack.canSendToWhatsApp) {
            Button(onClick = onSendToWhatsApp, modifier = Modifier.fillMaxWidth()) { Text("Add pack to WhatsApp") }
            Text(
                "Already added it? WhatsApp picks up new stickers in the pack automatically.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        } else {
            val needed = StickerPack.MIN_STICKERS - pack.stickers.size
            Text("Make $needed more to send this pack to WhatsApp.", textAlign = TextAlign.Center)
        }
        OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Make another") }
    }
}

// The "Get it / Watch Ad / Later" popup

@Composable
private fun PaywallDialog(
    kind: Paywall,
    price: String,
    onGetUnlimited: () -> Unit,
    onWatchAd: () -> Unit,
    onLater: () -> Unit,
) {
    val (title, body) = when (kind) {
        Paywall.DailyLimit -> "Daily limit reached" to
            "You've made your ${UsageLimit.FREE_PER_DAY} free stickers for today. Watch a short ad to keep " +
            "going for the rest of today, or get Unlimited for a one-time $price."
        Paywall.GifLocked -> "GIFs are part of Unlimited" to
            "Turn GIFs into stickers, and make as many stickers as you like every day. " +
            "One-time $price, yours to keep."
    }
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(title, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = { Text(body, textAlign = TextAlign.Center) },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onGetUnlimited, modifier = Modifier.fillMaxWidth()) { Text("Get it – $price") }
                if (kind == Paywall.DailyLimit) {
                    OutlinedButton(onClick = onWatchAd, modifier = Modifier.fillMaxWidth()) { Text("Watch Ad") }
                }
                TextButton(onClick = onLater, modifier = Modifier.fillMaxWidth()) { Text("Later") }
            }
        },
    )
}

