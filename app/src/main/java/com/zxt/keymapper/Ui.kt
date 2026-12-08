package com.zxt.keymapper

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import org.json.JSONObject

// ---------------------------------------------------------------- state holder

class AppVM(val ctx: Context) {
    var version by mutableIntStateOf(0)

    fun bump() { version++ }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    fun save(p: Profile) {
        Store.saveProfile(ctx, p)
        KeyMapperService.instance?.reload()
        bump()
    }

    fun setActive(name: String) {
        Store.setActive(ctx, name)
        KeyMapperService.instance?.reload()
        bump()
    }

    /** Sends this app to the background (so the game / home screen is visible), then runs block. */
    fun backThen(delayMs: Long, block: () -> Unit) {
        if (KeyMapperService.instance == null) {
            toast("Turn on the KeyMapper service first")
            return
        }
        (ctx as Activity).moveTaskToBack(true)
        Handler(Looper.getMainLooper()).postDelayed({ block() }, delayMs)
    }

    fun connectGame(label: String, pkg: String) {
        val all = Store.profiles(ctx)
        val existing = all.firstOrNull { it.packageName == pkg }
        if (existing != null) {
            toast(label + " is already connected")
            setActive(existing.name)
            return
        }
        var name = label
        var n = 2
        while (all.any { it.name == name }) { name = label + " " + n; n++ }
        val p = Profile(name)
        p.packageName = pkg
        all.add(p)
        Store.saveProfiles(ctx, all)
        setActive(name)
    }

    fun launch(g: Profile, openEditor: Boolean) {
        val pkg = g.packageName ?: return
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            toast("App is not installed")
            return
        }
        Store.setActive(ctx, g.name)
        val svc = KeyMapperService.instance
        if (svc == null) toast("Service is off, mappings will not work yet") else svc.reload()
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        if (openEditor) {
            Handler(Looper.getMainLooper()).postDelayed({ KeyMapperService.instance?.overlay?.openEditor() }, 3500L)
        }
    }

    fun newProfile(n: String) {
        val all = Store.profiles(ctx)
        if (all.any { it.name == n }) { toast("Name already used"); return }
        all.add(Profile(n))
        Store.saveProfiles(ctx, all)
        setActive(n)
    }

    fun renameProfile(old: String, n: String) {
        val all = Store.profiles(ctx)
        if (all.any { it.name == n }) { toast("Name already used"); return }
        val t = all.firstOrNull { it.name == old } ?: return
        t.name = n
        Store.saveProfiles(ctx, all)
        setActive(n)
    }

    fun deleteProfile(name: String) {
        val all = Store.profiles(ctx)
        if (all.size <= 1) { toast("Keep at least one profile"); return }
        all.removeAll { it.name == name }
        Store.saveProfiles(ctx, all)
        setActive(all.first().name)
    }

    fun copyProfile(p: Profile) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("KeyMapper profile", p.toJson().toString(2)))
        toast("Profile copied")
    }

    fun pasteProfile() {
        try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            val p = Profile.fromJson(JSONObject(text))
            val all = Store.profiles(ctx)
            while (all.any { it.name == p.name }) p.name = p.name + " (2)"
            all.add(p)
            Store.saveProfiles(ctx, all)
            setActive(p.name)
            toast("Imported " + p.name)
        } catch (e: Exception) {
            toast("Clipboard does not hold a valid profile")
        }
    }
}

// ---------------------------------------------------------------- helpers

fun typeColor(t: MType): Color = when (t) {
    MType.TAP -> Accent
    MType.HOLD -> Pink
    MType.RAPID -> Orange
    MType.JOYSTICK -> Teal
    MType.AIM -> Color(0xFF4DA3FF)
    MType.MOUSE_L, MType.MOUSE_R -> Color(0xFFB388FF)
}

fun typeName(t: MType): String = when (t) {
    MType.TAP -> "Tap"
    MType.HOLD -> "Hold"
    MType.RAPID -> "Rapid tap"
    MType.JOYSTICK -> "Joystick"
    MType.AIM -> "Aim area"
    MType.MOUSE_L -> "Left click"
    MType.MOUSE_R -> "Right click"
}

fun keyText(m: Mapping): String =
    if (m.type == MType.JOYSTICK)
        Keys.name(m.up) + " " + Keys.name(m.left) + " " + Keys.name(m.down) + " " + Keys.name(m.right)
    else if (m.type == MType.AIM || m.type == MType.MOUSE_L || m.type == MType.MOUSE_R) "Mouse"
    else Keys.name(m.key)

fun modeName(m: MMode): String = when (m) {
    MMode.ONCE -> "Press once"
    MMode.HOLD_LOOP -> "Hold to repeat"
    MMode.TOGGLE -> "Toggle repeat"
}

fun stepText(s: Step): String = when (s.type) {
    StepType.WAIT -> "Wait " + s.ms + " ms"
    StepType.TAP -> "Tap (" + s.x.toInt() + ", " + s.y.toInt() + ")  hold " + s.ms + " ms"
    StepType.SWIPE -> "Swipe (" + s.x.toInt() + ", " + s.y.toInt() + ") to (" + s.x2.toInt() + ", " + s.y2.toInt() + ")  " + s.ms + " ms"
}

// ---------------------------------------------------------------- building blocks

@Composable
fun Header(title: String, sub: String) {
    Column(Modifier.padding(bottom = 6.dp)) {
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = TextHi)
        Text(sub, fontSize = 14.sp, color = TextLo)
    }
}

@Composable
fun Card2(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var m = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1)
    if (onClick != null) m = m.clickable { onClick() }
    Column(m.padding(16.dp), content = content)
}

@Composable
fun Pill(text: String, color: Color, filled: Boolean = false) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) color else color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = if (filled) Color.White else color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PrimaryButton(text: String, icon: ImageVector? = null, color: Color = Accent, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Accent else Surface2)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (selected) Color.White else TextLo, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Field(label: String, value: String, modifier: Modifier = Modifier, number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent,
            unfocusedBorderColor = Outline,
            focusedLabelColor = Accent,
            unfocusedLabelColor = TextLo,
            cursorColor = Accent,
            focusedTextColor = TextHi,
            unfocusedTextColor = TextHi
        )
    )
}

@Composable
fun FormDialog(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Surface1
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextHi)
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}

@Composable
fun TextPrompt(title: String, initial: String, onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var v by remember { mutableStateOf(initial) }
    FormDialog(
        title = title,
        onDismiss = onDismiss,
        actions = {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextLo) }
            TextButton(onClick = { if (v.isNotBlank()) onOk(v.trim()) }) {
                Text("OK", color = Accent, fontWeight = FontWeight.Bold)
            }
        }
    ) {
        Field("Name", v, Modifier.fillMaxWidth()) { v = it }
    }
}

@Composable
fun KeyCapture(onKey: (Int) -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) {
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = Surface1) {
            Column(
                Modifier
                    .padding(24.dp)
                    .focusRequester(fr)
                    .focusable()
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.keyCode != android.view.KeyEvent.KEYCODE_BACK) {
                            onKey(e.nativeKeyEvent.keyCode)
                            true
                        } else false
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Press a key", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextHi)
                Spacer(Modifier.height(6.dp))
                Text("on your keyboard or gamepad", color = TextLo)
                Spacer(Modifier.height(16.dp))
                Row {
                    TextButton(onClick = onClear) { Text("Clear key", color = Danger) }
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextLo) }
                }
            }
            LaunchedEffect(Unit) {
                try { fr.requestFocus() } catch (e: Exception) { }
            }
        }
    }
}

@Composable
fun KeyPick(label: String, code: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Surface2)
            .clickable { open = true }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextLo, modifier = Modifier.weight(1f))
        Pill(if (code == 0) "Not set" else Keys.name(code), if (code == 0) TextLo else Accent, filled = code != 0)
    }
    if (open) {
        KeyCapture(
            onKey = { onPick(it); open = false },
            onClear = { onPick(0); open = false },
            onDismiss = { open = false }
        )
    }
}

// ---------------------------------------------------------------- app shell

@Composable
fun App(vm: AppVM) {
    var tab by remember { mutableIntStateOf(0) }
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Surface1) {
                val items = listOf(
                    Pair("Games", Icons.Filled.Home),
                    Pair("Buttons", Icons.Filled.Create),
                    Pair("Macros", Icons.Filled.PlayArrow),
                    Pair("Settings", Icons.Filled.Settings)
                )
                items.forEachIndexed { i, item ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(item.second, contentDescription = item.first) },
                        label = { Text(item.first) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = TextHi,
                            indicatorColor = Accent,
                            unselectedIconColor = TextLo,
                            unselectedTextColor = TextLo
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> GamesScreen(vm) { tab = 1 }
                1 -> ButtonsScreen(vm)
                2 -> MacrosScreen(vm)
                else -> HomeScreen(vm)
            }
        }
    }
}

// ---------------------------------------------------------------- home

@Composable
fun HomeScreen(vm: AppVM) {
    val ctx = vm.ctx
    val on = remember(vm.version) { KeyMapperService.instance != null }
    val size = remember { Screen.size(ctx) }
    val active = remember(vm.version) { Store.active(ctx) }
    var markers by remember(vm.version) { mutableStateOf(Store.showMarkers(ctx)) }
    var pauseKey by remember(vm.version) { mutableIntStateOf(Store.pauseKey(ctx)) }
    var master by remember(vm.version) { mutableStateOf(Store.master(ctx)) }
    var aimBtn by remember(vm.version) { mutableStateOf(Store.aimButton(ctx)) }
    var keyLayerOn by remember(vm.version) { mutableStateOf(Store.keyLayer(ctx)) }
    var scopeOn by remember(vm.version) { mutableStateOf(Store.scopeGame(ctx)) }
    var keepOn by remember(vm.version) { mutableStateOf(Store.keepAlive(ctx)) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var aimKey by remember(vm.version) { mutableIntStateOf(Store.aimKey(ctx)) }
    var hideKey by remember(vm.version) { mutableIntStateOf(Store.hideKey(ctx)) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(400L)
            tick++
        }
    }
    val keysSeen = remember(tick) { KeyMapperService.keysSeen }
    val lastKey = remember(tick) { KeyMapperService.lastKeyName }
    val aimStatus = remember(tick) { KeyMapperService.aimStatus }
    val winKeys = remember(tick) { KeyMapperService.windowKeysSeen }
    val canDraw = remember(tick) { Settings.canDrawOverlays(ctx) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Header("Settings", "Service, hotkeys and display")

        Card2 {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("KeyMapper features", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (master) "On. Keys, macros, mouse and overlay are active."
                        else "Shut off. Nothing is active. Your layouts and macros are kept.",
                        color = TextLo, fontSize = 13.sp
                    )
                }
                Switch(
                    checked = master,
                    onCheckedChange = {
                        master = it
                        val svc = KeyMapperService.instance
                        if (svc != null) svc.setMaster(it) else Store.setMaster(ctx, it)
                        vm.bump()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
        }

        Card2 {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (on) Teal else Danger))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (on) "Service is running" else "Service is off", color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (on) "Your mappings and macros are live" else "Turn on KeyMapper in Accessibility settings",
                        color = TextLo, fontSize = 13.sp
                    )
                }
            }
            if (!on) {
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Open Accessibility settings") {
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
        }

        PrimaryButton("Edit layout over your game", Icons.Filled.Create) {
            vm.backThen(700L) { KeyMapperService.instance?.overlay?.openEditor() }
        }

        Card2 {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show key markers", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Draw your buttons over the game", color = TextLo, fontSize = 13.sp)
                }
                Switch(
                    checked = markers,
                    onCheckedChange = {
                        markers = it
                        Store.setShowMarkers(ctx, it)
                        KeyMapperService.instance?.reload()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
        }

        Card2 {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Floating AIM button", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Optional backup for the Shift key. Tap it to start or stop mouse aim.", color = TextLo, fontSize = 13.sp)
                }
                Switch(
                    checked = aimBtn,
                    onCheckedChange = {
                        aimBtn = it
                        Store.setAimButton(ctx, it)
                        KeyMapperService.instance?.overlay?.refreshAimButton()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
        }

        Card2 {
            Text("Keyboard and mouse test", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Press keys on your physical keyboard. If both counters stay at 0, Android is not passing keys to KeyMapper.",
                color = TextLo, fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Keys via accessibility", color = TextLo, modifier = Modifier.weight(1f))
                Text(keysSeen.toString(), color = if (keysSeen > 0) Teal else Danger, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Last key", color = TextLo, modifier = Modifier.weight(1f))
                Text(if (lastKey.isEmpty()) "none yet" else lastKey, color = TextHi)
            }
            Spacer(Modifier.height(6.dp))
            Text("Aim status", color = TextLo, fontSize = 12.sp)
            Text(aimStatus, color = TextHi, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Start / stop aim mode now", null, Surface2) {
                val svc = KeyMapperService.instance
                if (svc == null) vm.toast("Turn on the service first") else svc.toggleAim()
            }
        }

        Card2 {
            Text("Compatibility mode", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Use this if keys or the mouse do nothing. KeyMapper then receives them through its own window. " +
                    "Chat typing inside games may stop working while it is on.",
                color = TextLo, fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Display over other apps", color = TextLo, modifier = Modifier.weight(1f))
                Text(if (canDraw) "Allowed" else "Not allowed", color = if (canDraw) Teal else Danger, fontWeight = FontWeight.Bold)
            }
            if (!canDraw) {
                Spacer(Modifier.height(10.dp))
                PrimaryButton("Allow display over other apps", null, Surface2) {
                    ctx.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Receive keys through a KeyMapper window", color = TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Keys via window: " + winKeys, color = TextLo, fontSize = 12.sp)
                }
                Switch(
                    checked = keyLayerOn,
                    onCheckedChange = {
                        keyLayerOn = it
                        Store.setKeyLayer(ctx, it)
                        KeyMapperService.instance?.overlay?.refreshKeyLayer()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
        }

        Card2 {
            Text("Reliability", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Phones sometimes put KeyMapper to sleep, which makes the keyboard or mouse stop for a while.",
                color = TextLo, fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Stop Android from putting KeyMapper to sleep", null, Surface2) {
                try {
                    ctx.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (e: Exception) {
                    ctx.startActivity(
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Status notification", color = TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Keeps KeyMapper awake and adds Shut off and Hide buttons to the notification.", color = TextLo, fontSize = 12.sp)
                }
                Switch(
                    checked = keepOn,
                    onCheckedChange = { on ->
                        keepOn = on
                        Store.setKeepAlive(ctx, on)
                        if (on) {
                            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            startKeepAlive(ctx)
                        } else {
                            stopKeepAlive(ctx)
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Only react inside the connected game", color = TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Keys like Shift then work normally in other apps and in chat.", color = TextLo, fontSize = 12.sp)
                }
                Switch(
                    checked = scopeOn,
                    onCheckedChange = {
                        scopeOn = it
                        Store.setScopeGame(ctx, it)
                        KeyMapperService.instance?.reload()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
        }

        Card2 {
            Text("Hotkeys", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            KeyPick("Pause / resume mappings", pauseKey) {
                pauseKey = it
                Store.setPauseKey(ctx, it)
                KeyMapperService.instance?.reload()
            }
            Spacer(Modifier.height(8.dp))
            KeyPick("Aim mode on / off (mouse)", aimKey) {
                aimKey = it
                Store.setAimKey(ctx, it)
                KeyMapperService.instance?.reload()
            }
            Spacer(Modifier.height(8.dp))
            KeyPick("Hide / show overlay", hideKey) {
                hideKey = it
                Store.setHideKey(ctx, it)
                KeyMapperService.instance?.reload()
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Hide / show overlay now", null, Surface2) {
                val svc = KeyMapperService.instance
                if (svc == null) vm.toast("Turn on the service first") else svc.toggleHidden()
            }
        }

        Card2 {
            Text("Overview", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Profile", color = TextLo, modifier = Modifier.weight(1f))
                Text(active.name, color = TextHi)
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Buttons / macros", color = TextLo, modifier = Modifier.weight(1f))
                Text(active.mappings.size.toString() + " / " + active.macros.size, color = TextHi)
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Screen", color = TextLo, modifier = Modifier.weight(1f))
                Text(size.first.toString() + " x " + size.second + " px  " + ctx.resources.displayMetrics.densityDpi + " dpi", color = TextHi)
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Pause / resume", color = TextLo, modifier = Modifier.weight(1f))
                Text(Keys.name(pauseKey), color = TextHi)
            }
        }

        Card2 {
            Text("Heads-up", color = Orange, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "KeyMapper sends touches through Accessibility. Games with anti-cheat can detect that and ban accounts. " +
                    "Use it for casual games and apps, not competitive ones.",
                color = TextLo, fontSize = 13.sp
            )
        }
    }
}

// ---------------------------------------------------------------- buttons

@Composable
fun MenuItem(text: String, color: Color = TextHi, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text, color = color) }, onClick = onClick)
}

@Composable
fun ButtonsScreen(vm: AppVM) {
    val ctx = vm.ctx
    val profiles = remember(vm.version) { Store.profiles(ctx) }
    val active = remember(vm.version) { Store.active(ctx) }
    var pickOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Mapping?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Header("Buttons", "On-screen controls, one layout per game")

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface1)
                        .clickable { pickOpen = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Profile", color = TextLo, fontSize = 12.sp)
                        Text(active.name, color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("v", color = TextLo)
                }
                DropdownMenu(expanded = pickOpen, onDismissRequest = { pickOpen = false }, modifier = Modifier.background(Surface2)) {
                    profiles.forEach { p ->
                        MenuItem(p.name) { pickOpen = false; vm.setActive(p.name) }
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Box {
                Box(
                    Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Surface1).clickable { moreOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text("...", color = TextHi, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }, modifier = Modifier.background(Surface2)) {
                    MenuItem("New profile") { moreOpen = false; prompt = "new" }
                    MenuItem("Rename") { moreOpen = false; prompt = "rename" }
                    MenuItem("Copy as JSON") { moreOpen = false; vm.copyProfile(active) }
                    MenuItem("Paste from JSON") { moreOpen = false; vm.pasteProfile() }
                    MenuItem("Delete profile", Danger) { moreOpen = false; confirmDelete = true }
                }
            }
        }

        Card2 {
            Text("Sensitivity and timing", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            SliderRow("Joystick X sensitivity", active.joyX, 0.5f, 2f, { "%.1fx".format(it) }) {
                active.joyX = Math.round(it * 10f) / 10f
                vm.save(active)
            }
            SliderRow("Joystick Y sensitivity", active.joyY, 0.5f, 2f, { "%.1fx".format(it) }) {
                active.joyY = Math.round(it * 10f) / 10f
                vm.save(active)
            }
            SliderRow("Tap hold time", active.tapHold.toFloat(), 30f, 200f, { it.toInt().toString() + " ms" }) {
                active.tapHold = (Math.round(it / 10f) * 10).toLong()
                vm.save(active)
            }
            SliderRow("Macro speed", active.macroSpeed, 0.5f, 3f, { "%.1fx".format(it) }) {
                active.macroSpeed = Math.round(it * 10f) / 10f
                vm.save(active)
            }
            Spacer(Modifier.height(8.dp))
            Text("Mouse (aim mode)", color = TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Aim lock (middle)", !active.aimFree, Modifier.weight(1f)) {
                    active.aimFree = false
                    vm.save(active)
                }
                Chip("Free aim", active.aimFree, Modifier.weight(1f)) {
                    active.aimFree = true
                    vm.save(active)
                }
            }
            Text(
                if (active.aimFree) "Cursor moves freely. Click taps where it is, hold and drag to swipe."
                else "Cursor is locked in the middle. Moving the mouse turns the camera.",
                color = TextLo, fontSize = 12.sp
            )
            SliderRow("Mouse X sensitivity", active.mouseX, 0.1f, 5f, { "%.2fx".format(it) }) {
                active.mouseX = Math.round(it * 20f) / 20f
                vm.save(active)
            }
            SliderRow("Mouse Y sensitivity", active.mouseY, 0.1f, 5f, { "%.2fx".format(it) }) {
                active.mouseY = Math.round(it * 20f) / 20f
                vm.save(active)
            }
            SliderRow("Mouse DPI (your mouse)", active.mouseDpi, 400f, 3200f, { it.toInt().toString() + " DPI" }) {
                active.mouseDpi = (Math.round(it / 100f) * 100).toFloat()
                vm.save(active)
            }
        }

        if (active.mappings.isEmpty()) {
            Card2 {
                Text("No buttons yet", color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Open your game, tap the floating KM button and drop buttons onto your on-screen controls.", color = TextLo, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Open editor", Icons.Filled.Create) {
                    vm.backThen(700L) { KeyMapperService.instance?.overlay?.openEditor() }
                }
            }
        }

        active.mappings.forEach { m ->
            val c = typeColor(m.type)
            Card2(onClick = { editing = m }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(typeName(m.type).take(1), color = c, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(typeName(m.type), color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("X " + m.x.toInt() + "   Y " + m.y.toInt(), color = TextLo, fontSize = 13.sp)
                    }
                    Pill(keyText(m), c, filled = true)
                }
            }
        }
    }

    if (prompt == "new") TextPrompt("New profile", "", { vm.newProfile(it); prompt = "" }, { prompt = "" })
    if (prompt == "rename") TextPrompt("Rename profile", active.name, { vm.renameProfile(active.name, it); prompt = "" }, { prompt = "" })
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Surface1,
            title = { Text("Delete " + active.name + "?", color = TextHi) },
            text = { Text("Its buttons and macros will be removed.", color = TextLo) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteProfile(active.name) }) { Text("Delete", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = TextLo) }
            }
        )
    }
    editing?.let { m ->
        EditMappingDialog(vm, active, m) { editing = null }
    }
}

@Composable
fun EditMappingDialog(vm: AppVM, prof: Profile, m: Mapping, onClose: () -> Unit) {
    var x by remember { mutableStateOf(m.x.toInt().toString()) }
    var y by remember { mutableStateOf(m.y.toInt().toString()) }
    var p by remember {
        mutableStateOf(if (m.type == MType.JOYSTICK || m.type == MType.AIM) m.size.toInt().toString() else m.interval.toString())
    }
    var key by remember { mutableIntStateOf(m.key) }
    var up by remember { mutableIntStateOf(m.up) }
    var down by remember { mutableIntStateOf(m.down) }
    var left by remember { mutableIntStateOf(m.left) }
    var right by remember { mutableIntStateOf(m.right) }

    FormDialog(
        title = typeName(m.type) + " button",
        onDismiss = onClose,
        actions = {
            TextButton(onClick = { prof.mappings.remove(m); vm.save(prof); onClose() }) { Text("Delete", color = Danger) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Cancel", color = TextLo) }
            TextButton(onClick = {
                m.x = x.toFloatOrNull() ?: m.x
                m.y = y.toFloatOrNull() ?: m.y
                m.key = key; m.up = up; m.down = down; m.left = left; m.right = right
                val v = p.toFloatOrNull()
                if (v != null) {
                    if (m.type == MType.JOYSTICK || m.type == MType.AIM) m.size = v.coerceIn(60f, 600f)
                    else if (m.type == MType.RAPID) m.interval = v.toLong().coerceIn(60L, 1000L)
                }
                vm.save(prof)
                onClose()
            }) { Text("Save", color = Accent, fontWeight = FontWeight.Bold) }
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("X (px)", x, Modifier.weight(1f), true) { x = it }
            Field("Y (px)", y, Modifier.weight(1f), true) { y = it }
        }
        if (m.type == MType.JOYSTICK) {
            KeyPick("Up", up) { up = it }
            KeyPick("Down", down) { down = it }
            KeyPick("Left", left) { left = it }
            KeyPick("Right", right) { right = it }
            Field("Joystick radius (px)", p, Modifier.fillMaxWidth(), true) { p = it }
        } else {
            if (m.type == MType.TAP || m.type == MType.HOLD || m.type == MType.RAPID) KeyPick("Key", key) { key = it }
            if (m.type == MType.AIM) Field("Aim area radius (px)", p, Modifier.fillMaxWidth(), true) { p = it }
            if (m.type == MType.RAPID) Field("Tap interval (ms)", p, Modifier.fillMaxWidth(), true) { p = it }
        }
    }
}

// ---------------------------------------------------------------- macros

@Composable
fun MacrosScreen(vm: AppVM) {
    val ctx = vm.ctx
    val prof = remember(vm.version) { Store.active(ctx) }
    var editing by remember { mutableStateOf<Macro?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Header("Macros", "Record taps and swipes, replay them with one key")

        PrimaryButton("Record new macro", Icons.Filled.Add) {
            vm.backThen(700L) { KeyMapperService.instance?.overlay?.openRecorder() }
        }
        PrimaryButton("Create empty macro", null, Surface2) {
            val mc = Macro(prof.nextMacroId(), "Macro " + (prof.macros.size + 1))
            prof.macros.add(mc)
            vm.save(prof)
            editing = mc
        }

        if (prof.macros.isEmpty()) {
            Card2 {
                Text("No macros yet", color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tap Record, do your taps and swipes on the screen that appears, then save. " +
                        "Timing between actions is recorded too. Set a trigger key afterwards.",
                    color = TextLo, fontSize = 13.sp
                )
            }
        }

        prof.macros.forEach { mc ->
            Card2(onClick = { editing = mc }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(mc.name, color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        val acts = mc.steps.count { it.type != StepType.WAIT }
                        Text(
                            acts.toString() + " actions   " + "%.1f".format(mc.totalMs() / 1000f) + " s",
                            color = TextLo, fontSize = 13.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill(modeName(mc.mode), Teal)
                            Pill(if (mc.key == 0) "No key" else Keys.name(mc.key), if (mc.key == 0) TextLo else Accent, filled = mc.key != 0)
                        }
                    }
                    IconButton(onClick = {
                        vm.backThen(1500L) { KeyMapperService.instance?.testMacro(mc) }
                    }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Test", tint = Teal)
                    }
                }
            }
        }
    }

    editing?.let { mc ->
        EditMacroDialog(vm, prof, mc) { editing = null }
    }
}

@Composable
fun EditMacroDialog(vm: AppVM, prof: Profile, m: Macro, onClose: () -> Unit) {
    var name by remember { mutableStateOf(m.name) }
    var mode by remember { mutableStateOf(m.mode) }
    var key by remember { mutableIntStateOf(m.key) }
    var loopDelay by remember { mutableStateOf(m.loopDelay.toString()) }
    val steps = remember { mutableStateListOf<Step>().apply { addAll(m.steps.map { it.copy() }) } }
    var stepEdit by remember { mutableIntStateOf(-1) }

    FormDialog(
        title = "Edit macro",
        onDismiss = onClose,
        actions = {
            TextButton(onClick = { prof.macros.remove(m); vm.save(prof); onClose() }) { Text("Delete", color = Danger) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Cancel", color = TextLo) }
            TextButton(onClick = {
                m.name = if (name.isBlank()) "Macro" else name.trim()
                m.mode = mode
                m.key = key
                m.loopDelay = loopDelay.toLongOrNull() ?: m.loopDelay
                m.steps.clear()
                m.steps.addAll(steps)
                vm.save(prof)
                onClose()
            }) { Text("Save", color = Accent, fontWeight = FontWeight.Bold) }
        }
    ) {
        Field("Name", name, Modifier.fillMaxWidth()) { name = it }
        KeyPick("Trigger key", key) { key = it }
        Text("Play mode", color = TextLo, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Once", mode == MMode.ONCE, Modifier.weight(1f)) { mode = MMode.ONCE }
            Chip("Hold", mode == MMode.HOLD_LOOP, Modifier.weight(1f)) { mode = MMode.HOLD_LOOP }
            Chip("Toggle", mode == MMode.TOGGLE, Modifier.weight(1f)) { mode = MMode.TOGGLE }
        }
        Text(
            when (mode) {
                MMode.ONCE -> "Runs once each time you press the key."
                MMode.HOLD_LOOP -> "Repeats while you hold the key, stops when you let go."
                MMode.TOGGLE -> "Press once to start repeating, press again to stop."
            },
            color = TextLo, fontSize = 12.sp
        )
        if (mode != MMode.ONCE) {
            Field("Pause between loops (ms)", loopDelay, Modifier.fillMaxWidth(), true) { loopDelay = it }
        }
        Text("Actions (" + steps.size + ")", color = TextLo, fontSize = 13.sp)
        steps.forEachIndexed { i, s ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2)
                    .clickable { stepEdit = i }.padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text((i + 1).toString(), color = Accent, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(stepText(s), color = TextHi, fontSize = 13.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { steps.removeAt(i) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = Danger)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("+ Wait", false) { steps.add(Step.wait(100L)) }
            Chip("+ Tap", false) {
                val sz = Screen.size(vm.ctx)
                steps.add(Step.tap(sz.first / 2f, sz.second / 2f, 60L))
            }
        }
    }

    if (stepEdit >= 0 && stepEdit < steps.size) {
        StepDialog(
            step = steps[stepEdit],
            onSave = { steps[stepEdit] = it; stepEdit = -1 },
            onClose = { stepEdit = -1 }
        )
    }
}

@Composable
fun StepDialog(step: Step, onSave: (Step) -> Unit, onClose: () -> Unit) {
    var x by remember { mutableStateOf(step.x.toInt().toString()) }
    var y by remember { mutableStateOf(step.y.toInt().toString()) }
    var x2 by remember { mutableStateOf(step.x2.toInt().toString()) }
    var y2 by remember { mutableStateOf(step.y2.toInt().toString()) }
    var ms by remember { mutableStateOf(step.ms.toString()) }

    FormDialog(
        title = when (step.type) {
            StepType.WAIT -> "Wait"
            StepType.TAP -> "Tap"
            StepType.SWIPE -> "Swipe"
        },
        onDismiss = onClose,
        actions = {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Cancel", color = TextLo) }
            TextButton(onClick = {
                val s = step.copy()
                s.x = x.toFloatOrNull() ?: s.x
                s.y = y.toFloatOrNull() ?: s.y
                s.x2 = x2.toFloatOrNull() ?: s.x2
                s.y2 = y2.toFloatOrNull() ?: s.y2
                s.ms = ms.toLongOrNull() ?: s.ms
                onSave(s)
            }) { Text("Save", color = Accent, fontWeight = FontWeight.Bold) }
        }
    ) {
        if (step.type != StepType.WAIT) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("X", x, Modifier.weight(1f), true) { x = it }
                Field("Y", y, Modifier.weight(1f), true) { y = it }
            }
        }
        if (step.type == StepType.SWIPE) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("End X", x2, Modifier.weight(1f), true) { x2 = it }
                Field("End Y", y2, Modifier.weight(1f), true) { y2 = it }
            }
        }
        val msLabel = when (step.type) {
            StepType.WAIT -> "Wait (ms)"
            StepType.TAP -> "Hold (ms)"
            StepType.SWIPE -> "Duration (ms)"
        }
        Field(msLabel, ms, Modifier.fillMaxWidth(), true) { ms = it }
    }
}


// ---------------------------------------------------------------- games

class AppEntry(val label: String, val pkg: String)

fun loadApps(ctx: Context): List<AppEntry> {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    @Suppress("DEPRECATION")
    val list = pm.queryIntentActivities(i, 0)
    return list
        .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
        .filter { it.pkg != ctx.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

@Composable
fun AppIcon(ctx: Context, pkg: String, sizeDp: Int) {
    val px = (sizeDp * ctx.resources.displayMetrics.density).toInt()
    val bmp = remember(pkg) {
        try {
            ctx.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }
    val shape = RoundedCornerShape((sizeDp / 4).dp)
    if (bmp != null) {
        Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(sizeDp.dp).clip(shape))
    } else {
        Box(Modifier.size(sizeDp.dp).clip(shape).background(Surface2))
    }
}

@Composable
fun AppPicker(vm: AppVM, onPick: (AppEntry) -> Unit, onClose: () -> Unit) {
    val apps = remember { loadApps(vm.ctx) }
    var q by remember { mutableStateOf("") }
    val shown = remember(q) { apps.filter { it.label.contains(q, ignoreCase = true) } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Surface1) {
            Column(Modifier.padding(20.dp)) {
                Text("Choose a game", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextHi)
                Spacer(Modifier.height(12.dp))
                Field("Search", q, Modifier.fillMaxWidth()) { q = it }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(400.dp)) {
                    items(shown) { a ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(a) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(vm.ctx, a.pkg, 40)
                            Spacer(Modifier.width(12.dp))
                            Text(a.label, color = TextHi, fontSize = 15.sp)
                        }
                    }
                }
                TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) {
                    Text("Cancel", color = TextLo)
                }
            }
        }
    }
}

@Composable
fun GameCard(vm: AppVM, g: Profile, modifier: Modifier, onSettings: () -> Unit, onUnlink: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Surface1).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(vm.ctx, g.packageName ?: "", 64)
        Spacer(Modifier.height(8.dp))
        Text(g.name, color = TextHi, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(g.mappings.size.toString() + " buttons, " + g.macros.size + " macros", color = TextLo, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Chip("Play", true, Modifier.fillMaxWidth()) { vm.launch(g, false) }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Layout", false, Modifier.weight(1f)) { vm.launch(g, true) }
            Chip("Unlink", false, Modifier.weight(1f)) { onUnlink() }
        }
        Spacer(Modifier.height(6.dp))
        Chip("Settings", false, Modifier.fillMaxWidth()) { onSettings() }
    }
}

@Composable
fun GamesScreen(vm: AppVM, openButtons: () -> Unit) {
    val ctx = vm.ctx
    val games = remember(vm.version) { Store.profiles(ctx).filter { it.packageName != null } }
    var picking by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf<Profile?>(null) }
    var guide by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Header("Games", "Connect a game, then launch it with its key layout")
        PrimaryButton("Add game", Icons.Filled.Add) { picking = true }
        PrimaryButton("How it works", null, Surface2) { guide = true }

        if (games.isEmpty()) {
            Card2 {
                Text("No games connected", color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tap Add game and pick an installed app. It gets its own layout and macros. " +
                        "Tap Play to open it with that layout, or Layout to open it and edit the buttons.",
                    color = TextLo, fontSize = 13.sp
                )
            }
        }

        games.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { g -> GameCard(vm, g, Modifier.weight(1f), { vm.setActive(g.name); openButtons() }) { unlinking = g } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    if (guide) GuideDialog { guide = false }
    if (picking) {
        AppPicker(vm, onPick = { vm.connectGame(it.label, it.pkg); picking = false }, onClose = { picking = false })
    }
    unlinking?.let { g ->
        AlertDialog(
            onDismissRequest = { unlinking = null },
            containerColor = Surface1,
            title = { Text("Unlink " + g.name + "?", color = TextHi) },
            text = { Text("The layout is kept as a normal profile. It just won't launch the game or switch automatically.", color = TextLo) },
            confirmButton = {
                TextButton(onClick = { g.packageName = null; vm.save(g); unlinking = null }) { Text("Unlink", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { unlinking = null }) { Text("Cancel", color = TextLo) }
            }
        )
    }
}

@Composable
fun SliderRow(label: String, value: Float, min: Float, max: Float, fmt: (Float) -> String, onDone: (Float) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = TextLo, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(fmt(v), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = v,
            onValueChange = { v = it },
            onValueChangeFinished = { onDone(v) },
            valueRange = min..max,
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Outline)
        )
    }
}


// ---------------------------------------------------------------- guide

@Composable
fun GuideStep(n: String, title: String, body: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(Accent),
            contentAlignment = Alignment.Center
        ) {
            Text(n, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(body, color = TextLo, fontSize = 13.sp)
        }
    }
}

@Composable
fun GuideDialog(onClose: () -> Unit) {
    FormDialog(
        title = "How it works",
        onDismiss = onClose,
        actions = {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Got it", color = Accent, fontWeight = FontWeight.Bold) }
        }
    ) {
        GuideStep("1", "Turn on the service", "Settings tab, Open Accessibility settings, then switch KeyMapper on.")
        GuideStep("2", "Add a game", "Games tab, Add game, pick it from your apps. Each game keeps its own layout and sensitivity.")
        GuideStep("3", "Place buttons", "Tap Layout on the game card. Tap + Tap, drag the circle onto a game button, tap Set key and press a keyboard key. Tap Save when done.")
        GuideStep("4", "Movement and aiming", "+ Joystick asks for 4 keys (up, down, left, right). Put its circle inside the game's move area: pressing W puts a finger on the middle and drags it up, like a dynamic stick. For the mouse add + Aim area, + L-click and + R-click, then press Shift in the game to turn mouse aim on or off. The Aim area is where the camera finger drags.")
        GuideStep("5", "Sensitivity", "Tap Settings on the game card. Joystick, mouse and macro sliders there only change that game.")
        GuideStep("6", "Hide the overlay", "Long-press the floating KM button or press F2 to hide everything instantly. Press F2 again to bring it back. Your keys keep working.")
    }
}
