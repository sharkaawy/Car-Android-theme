package com.sharkaawy.carlauncher.phone

import android.content.Intent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import kotlinx.coroutines.launch
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Home
import androidx.compose.ui.Alignment
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.Direction
import com.sharkaawy.carlauncher.shared.Protocol
import com.sharkaawy.carlauncher.shared.TransferLog
import com.sharkaawy.carlauncher.shared.TripsCsv
import com.sharkaawy.carlauncher.shared.UnitItem
import java.text.DateFormat
import kotlin.math.roundToInt
import java.util.Date

/** The look of the design: a deep indigo night with a magenta glow at the top left and a blue one at the top right, frosted cards, the Cairo font and the orange accent. */
private val Night = Color(0xFF0A0E14)

/** The car unit's palette (plum → indigo → blue, slightly deepened for night), as gradient stops. */
internal val PhoneBands: Array<Pair<Float, Color>> get() = PhoneLook.bandStops

private val Cairo = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.cairo_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(R.font.cairo_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(R.font.cairo_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(R.font.cairo_bold, FontWeight.Bold),
)

/** Montserrat for English, Cairo for Arabic. */
private val Montserrat = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.montserrat_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(R.font.montserrat_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(R.font.montserrat_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(R.font.montserrat_bold, FontWeight.Bold),
)

private fun androidx.compose.material3.Typography.withFamily(f: androidx.compose.ui.text.font.FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f), displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f), headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f), titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f), bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f), labelSmall = labelSmall.copy(fontFamily = f),
)

@Composable
fun PhoneTheme(content: @Composable () -> Unit) {
    val light = PhoneLook.light
    val glass = if (light) Color(0xFFF4F5F9) else Color(0x2EFFFFFF)
    val ink = PhoneColors.ink
    val pageColour = PhoneLook.picked(PhoneLook.Part.PAGE)
    val cardColour = PhoneLook.picked(PhoneLook.Part.CARD)
    val font = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) Cairo else Montserrat
    // The phone's bars follow the background: dark icons on white, light icons on the dark background.
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) androidx.compose.runtime.SideEffect {
        (view.context as? android.app.Activity)?.window?.let { w ->
            val page = pageColour?.copy(alpha = 1f)
            val bar = page?.toArgb() ?: if (light) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#0A0E14")
            val brightBar = page?.let { it.luminance() > 0.5f } ?: light
            w.statusBarColor = bar
            if (android.os.Build.VERSION.SDK_INT >= 27) w.navigationBarColor = bar
            val c = androidx.core.view.WindowCompat.getInsetsController(w, view)
            c.isAppearanceLightStatusBars = brightBar
            if (android.os.Build.VERSION.SDK_INT >= 27) c.isAppearanceLightNavigationBars = brightBar
        }
    }
    MaterialTheme(
        typography = androidx.compose.material3.Typography().withFamily(font),
        colorScheme = if (light) androidx.compose.material3.lightColorScheme(
            primary = Orange1, onPrimary = Color.White,
            background = Color.White, onBackground = ink,
            surface = cardColour ?: glass, onSurface = ink,
            surfaceVariant = Color(0xFFE9EBF2), onSurfaceVariant = PhoneColors.muted(Color(0xFF5B6075)),
            surfaceContainerLowest = Color.White, surfaceContainerLow = glass, surfaceContainer = Color(0xFFEEF0F5),
            surfaceContainerHigh = Color.White, surfaceContainerHighest = glass,
            secondaryContainer = PhoneLook.accent.copy(alpha = 0.18f), outline = Color(0x33000000), outlineVariant = Color(0x1F000000),
        ) else darkColorScheme(
            primary = Orange1, onPrimary = Color(0xFF22204A),
            background = Night, onBackground = ink,
            surface = cardColour ?: glass, onSurface = ink,
            surfaceVariant = Color(0x38FFFFFF), onSurfaceVariant = PhoneColors.muted(Color(0xFF9DA2C2)),
            surfaceContainerLowest = glass, surfaceContainerLow = glass, surfaceContainer = Color(0x4D0A0E14),
            surfaceContainerHigh = Color(0xFF3A3068), surfaceContainerHighest = glass,
            secondaryContainer = PhoneLook.accent.copy(alpha = 0.3f), outline = Color(0x4DFFFFFF), outlineVariant = Color(0x33FFFFFF),
        ),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides ink,
            androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.merge(androidx.compose.ui.text.TextStyle(fontFamily = font)),
        ) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    // The same background as the car unit: plum → indigo → blue, blended corner to corner, with a soft darker bottom.
                    if (pageColour != null) drawRect(pageColour)
                    else if (light) drawRect(Color.White)
                    else {
                        drawRect(androidx.compose.ui.graphics.Brush.linearGradient(*PhoneBands, start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(size.width, size.height)))
                        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0x55000000))))
                    }
                }
                content()
            }
        }
    }
}

@Composable
fun PhoneScreens(tab: Int, onTab: (Int) -> Unit) {
    val message by Hub.message.collectAsStateWithLifecycle()
    val version by Hub.version.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val drawer = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // A short message (done, failed, paired…) is shown under the tabs until it is read: it clears itself after a moment.
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(5000); Hub.clearMessage() } }
    LaunchedEffect(Unit) { Hub.checkLatest() }
    val newer = version.status == com.sharkaawy.carlauncher.shared.VersionStatus.NEWER_AVAILABLE
    val garageDue = garageReminderCount()
    val chatUnread by ChatHub.unread.collectAsStateWithLifecycle()
    val noticesUnseen by NoticeHub.unseen.collectAsStateWithLifecycle()
    // Without an activated screen the customer app closes these pages (files and trips) and some actions (see LicenceGate).
    val licensed by Hub.licensed.collectAsStateWithLifecycle()
    val askActivation by Hub.askActivation.collectAsStateWithLifecycle()
    val lockedPages = if (licensed) emptySet() else setOf(1, 3)
    if (askActivation) ActivationDialog(onTab) { Hub.dismissActivation() }
    // The free week can end while the app is open: look again on every page change.
    LaunchedEffect(tab) { Hub.updateLicensed() }
    val licenceIcon = if (BuildConfig.OWNER_TOOLS) Icons.Rounded.VpnKey else Icons.Rounded.VerifiedUser
    val licenceLabel = if (BuildConfig.OWNER_TOOLS) R.string.tab_licenses else R.string.tab_activation
    // Every page, in the side menu: (page number, icon, name). The bottom bar keeps the five used most.
    val pages = listOf(
        Triple(0, Icons.Rounded.Home, R.string.tab_home), Triple(1, Icons.Rounded.CloudUpload, R.string.tab_files),
        Triple(2, Icons.Rounded.MusicNote, R.string.tab_player), Triple(3, Icons.Rounded.Route, R.string.tab_trips),
        Triple(5, licenceIcon, licenceLabel), Triple(6, Icons.Rounded.SystemUpdate, R.string.tab_update),
        Triple(4, Icons.Rounded.History, R.string.tab_log), Triple(7, Icons.Rounded.Settings, R.string.tab_settings),
        Triple(21, Icons.Rounded.Palette, R.string.tab_look),
        Triple(13, Icons.Rounded.Build, R.string.tab_maint), Triple(14, Icons.Rounded.ReceiptLong, R.string.tab_garage),
        Triple(19, Icons.Rounded.Luggage, R.string.tab_travel), Triple(20, Icons.Rounded.Public, R.string.tab_roadtrip),
    ) + (if (BuildConfig.OWNER_TOOLS) listOf(
        Triple(8, Icons.Rounded.ShoppingCart, R.string.site_orders), Triple(10, Icons.Rounded.Autorenew, R.string.site_renewals),
        Triple(11, Icons.Rounded.AttachMoney, R.string.site_prices), Triple(12, Icons.Rounded.Edit, R.string.site_texts),
    ) else listOf(Triple(9, Icons.Rounded.Call, R.string.tab_contact))) +
        Triple(15, Icons.Rounded.Forum, if (BuildConfig.OWNER_TOOLS) R.string.chat_title_owner else R.string.chat_title) +
        (if (BuildConfig.OWNER_TOOLS) listOf(Triple(16, Icons.Rounded.Campaign, R.string.notice_page), Triple(18, Icons.Rounded.PhoneAndroid, R.string.inst_page), Triple(22, Icons.Rounded.Speed, R.string.lab_page), Triple(23, Icons.Rounded.Bluetooth, R.string.ct_page)) else listOf(Triple(17, Icons.Rounded.Notifications, R.string.notice_page)))
    // The side menu in groups: (group title, the pages in it).
    val groups = if (BuildConfig.OWNER_TOOLS) listOf(
        R.string.nav_main to listOf(0, 1, 2, 3, 14, 13, 19, 20), R.string.nav_customers to listOf(15, 16, 18, 23, 22, 5), R.string.nav_site to listOf(8, 10, 11, 12), R.string.nav_system to listOf(21, 6, 4, 7),
    ) else listOf(
        R.string.nav_main to listOf(0, 1, 2, 3, 14, 13, 19, 20), R.string.nav_licence to listOf(5, 17, 15, 9), R.string.nav_system to listOf(21, 6, 4, 7),
    )
    androidx.compose.material3.ModalNavigationDrawer(
        drawerState = drawer,
        // On the car log (14) a swipe moves between its pages, so there the menu opens from its button only (a swipe still closes it).
        gesturesEnabled = tab != 14 || drawer.isOpen,
        drawerContent = {
            val menuColour = PhoneLook.picked(PhoneLook.Part.MENU)
            androidx.compose.material3.ModalDrawerSheet(drawerContainerColor = menuColour ?: if (PhoneLook.light) Color.White else Color(0xFF3F2E6C), modifier = Modifier.fillMaxWidth(0.9f)) {
                // The whole menu scrolls, so the last groups are reachable on a small screen.
                val menuFill = when {
                    menuColour != null -> Modifier.background(menuColour)
                    PhoneLook.light -> Modifier.background(Color.White)
                    else -> Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(*PhoneBands))
                }
                Column(Modifier.fillMaxSize().then(menuFill).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    DrawerHeader(onTab) { scope.launch { drawer.close() } }
                    for ((title, group) in groups) {
                        SectionTitle(stringResource(title), Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 4.dp))
                        for ((page, icon, label) in group.mapNotNull { g -> pages.firstOrNull { it.first == g } }) {
                            val on = tab == page
                            Row(
                                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(52.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                                    .then(if (on) Modifier.background(OrangeBrush).border(1.5.dp, OrangeEdge, androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                                        else Modifier.background(PhoneColors.menuItem).then(PhoneColors.menuEdge?.let { Modifier.border(1.dp, it, androidx.compose.foundation.shape.RoundedCornerShape(26.dp)) } ?: Modifier))
                                    .clickable { onTab(page); scope.launch { drawer.close() } }.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(icon, null, Modifier.size(26.dp), tint = if (on) OnOrange else Orange1)
                                Text(stringResource(label), Modifier.weight(1f), fontSize = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) OnOrange else PhoneColors.ink)
                                if (page in lockedPages) Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp), tint = if (on) OnOrange else MaterialTheme.colorScheme.onSurfaceVariant)
                                if (page == 15 && chatUnread > 0) androidx.compose.material3.Badge { Text(chatUnread.toString()) }
                                else if (page == 17 && noticesUnseen > 0) androidx.compose.material3.Badge { Text(noticesUnseen.toString()) }
                                else if ((page == 6 && newer) || (page == 14 && garageDue > 0)) androidx.compose.material3.Badge()
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = if (on) OnOrange else PhoneColors.text.copy(alpha = 0.8f))
                            }
                        }
                    }
                    Text(stringResource(R.string.app_name) + " " + BuildConfig.VERSION_NAME, Modifier.padding(horizontal = 28.dp, vertical = 14.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                }
            }
        },
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                if (tab == 0) HomeHeader(newer || chatUnread > 0 || noticesUnseen > 0) { scope.launch { drawer.open() } }
                else Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ scope.launch { drawer.open() } }) {
                        BadgedBox({ if (newer || chatUnread > 0 || noticesUnseen > 0) Badge() }) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu_open), Modifier.size(30.dp)) }
                    }
                    Text(stringResource(pages.firstOrNull { it.first == tab }?.third ?: R.string.tab_home), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            },
            bottomBar = {
                PhoneNavBar(listOf(0, 1, 2, 3, 5).mapNotNull { id -> pages.firstOrNull { it.first == id }?.let { NavPage(it.first, it.second, it.third) } }, tab, onTab)
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                message?.let {
                    Card(Modifier.fillMaxWidth()) { Text(stringResource(it.res, *it.args.toTypedArray()), Modifier.padding(12.dp), fontSize = 16.sp) }
                }
                // The customer's free week, counted down on the home page, with the way to activate.
                val onTrial by Hub.onTrial.collectAsStateWithLifecycle()
                val trialLeft by Hub.trialDaysLeft.collectAsStateWithLifecycle()
                if (tab == 0 && onTrial && trialLeft > 0) Card(Modifier.fillMaxWidth().clickable { onTab(5) }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Star, null, tint = OnOrange)
                        Text(stringResource(R.string.lock_trial_left, trialLeft), Modifier.weight(1f), fontSize = 14.sp)
                        Text(stringResource(R.string.lock_activate_short), color = OnOrange, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                when (tab) {
                    0 -> HomeTab(onTab)
                    1 -> if (1 in lockedPages) LockedPage(R.string.lock_files_title, R.string.lock_files_body, onTab) else FilesTab()
                    2 -> PlayerTab()
                    3 -> if (3 in lockedPages) LockedPage(R.string.lock_trips_title, R.string.lock_trips_body, onTab) else TripsTab()
                    4 -> LogTab(context)
                    13 -> MaintTab()
                    14 -> GarageTab()
                    19 -> TravelCheckTab(onTab)
                    20 -> RoadTripTab()
                    21 -> LookTab()
                    6 -> UpdateTab()
                    7 -> SettingsTab(onTab)
                    8 -> if (BuildConfig.OWNER_TOOLS) SiteTab(0)
                    10 -> if (BuildConfig.OWNER_TOOLS) SiteTab(1)
                    11 -> if (BuildConfig.OWNER_TOOLS) SiteTab(2)
                    12 -> if (BuildConfig.OWNER_TOOLS) SiteTab(3)
                    9 -> if (!BuildConfig.OWNER_TOOLS) ContactTab(context, onTab)
                    15 -> ChatTab()
                    16 -> if (BuildConfig.OWNER_TOOLS) NoticesTab()
                    17 -> if (!BuildConfig.OWNER_TOOLS) MyNoticesTab()
                    18 -> if (BuildConfig.OWNER_TOOLS) InstallsTab()
                    22 -> if (BuildConfig.OWNER_TOOLS) ReadingsLabTab()
                    23 -> if (BuildConfig.OWNER_TOOLS) CarTestTab()
                    else -> if (BuildConfig.OWNER_TOOLS) LicensesTab(context) else ActivationTab(context, onTab)
                }
            }
        }
    }
}

/** The top of the home page: the menu button and the app name on one side, a short user pill on the other. */
@Composable
private fun HomeHeader(newer: Boolean, openMenu: () -> Unit) {
    val account by Hub.account.collectAsStateWithLifecycle()
    val owner by Hub.owner.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val device by Hub.device.collectAsStateWithLifecycle()
    val isOwner = BuildConfig.OWNER_TOOLS
    val name: String? = if (isOwner) owner?.let { com.sharkaawy.carlauncher.shared.License.fingerprint(it.publicHex) } else account.user
    val cal = remember { java.util.Calendar.getInstance() }
    val date = remember { java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.getDefault()).format(cal.time) }
    val d = device
    val vip = d?.status == com.sharkaawy.carlauncher.shared.DeviceStatus.LICENSED && d.expiresMs <= 0L && d.graceDaysLeft < 0
    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(40.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(PhoneColors.veil(0x1F)).border(1.dp, PhoneColors.veil(0x17), androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).clickable(onClick = openMenu),
            contentAlignment = Alignment.Center,
        ) { BadgedBox({ if (newer) Badge() }) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu_open), Modifier.size(22.dp)) } }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(stringResource(if (com.sharkaawy.carlauncher.shared.HomeFigures.morning(cal.get(java.util.Calendar.HOUR_OF_DAY))) R.string.home_hello_morning else R.string.home_hello_evening), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (vip) Icon(Icons.Rounded.Star, stringResource(R.string.home_vip), Modifier.size(16.dp), tint = Orange1)
            }
            Text(date, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (unit != null) ConnChip()
        Box(
            Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape).background(PhoneColors.veil(0x1F)).border(1.5.dp, Orange1, androidx.compose.foundation.shape.CircleShape).clickable(onClick = openMenu),
            contentAlignment = Alignment.Center,
        ) {
            if (name != null && !isOwner) Text(name.take(1).uppercase(), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Orange1)
            else Icon(if (isOwner) Icons.Rounded.VpnKey else Icons.Rounded.Person, stringResource(if (name != null) R.string.drawer_signed_in else R.string.drawer_guest), Modifier.size(18.dp), tint = Orange1)
        }
    }
}

/**
 * The top of the side menu: who is using the app. The owner app shows the owner key (its short code stands for the user name) or a button to
 * make or restore it; the customer app shows the account's user name with a log-out, or a login button. Both lead to the page that holds them.
 */
@Composable
private fun DrawerHeader(onTab: (Int) -> Unit, close: () -> Unit) {
    val owner by Hub.owner.collectAsStateWithLifecycle()
    val account by Hub.account.collectAsStateWithLifecycle()
    val isOwner = BuildConfig.OWNER_TOOLS
    val name: String? = if (isOwner) owner?.let { com.sharkaawy.carlauncher.shared.License.fingerprint(it.publicHex) } else account.user
    Box(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).background(PhoneColors.veil(0x1F)).border(1.dp, PhoneColors.veil(0x26), androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher), null, Modifier.align(Alignment.TopEnd).padding(14.dp).size(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(11.dp)))
        Column(Modifier.padding(start = 24.dp, end = 20.dp, top = 22.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp).border(2.dp, Orange1, androidx.compose.foundation.shape.CircleShape).padding(3.dp).background(Color(0xFF3A2F6E), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    if (!isOwner && name != null) Text(name.take(1).uppercase(), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    else Icon(if (isOwner) Icons.Rounded.VpnKey else Icons.Rounded.Person, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        when { isOwner && name != null -> stringResource(R.string.drawer_owner); name != null -> name; isOwner -> stringResource(R.string.drawer_no_key); else -> stringResource(R.string.drawer_guest) },
                        fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                    )
                    Text(
                        when { isOwner && name != null -> stringResource(R.string.drawer_key_code, name); name != null -> stringResource(R.string.drawer_signed_in); else -> stringResource(R.string.app_name) },
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (name == null) {
                    // Not signed in: one button to the page where the key (owner) or the account (customer) is set up.
                    Button({ onTab(5); close() }) { Text(stringResource(if (isOwner) R.string.drawer_key_btn else R.string.acct_login), fontSize = 14.sp) }
                } else if (!isOwner) {
                    Button({ Hub.logout() }) { Text(stringResource(R.string.acct_logout), fontSize = 14.sp) }
                } else {
                    Button({ onTab(5); close() }) { Text(stringResource(R.string.drawer_key_btn), fontSize = 14.sp) }
                }
            }
        }
    }
}

/** The owner's box for the release notes every app shows next to "update": saved on the server; empty = the notes written in the build. */
@Composable
private fun NotesEditor() {
    val saved by Hub.notes.collectAsStateWithLifecycle()
    var text by remember(saved) { mutableStateOf(saved ?: "") }
    LaunchedEffect(Unit) { Hub.loadNotes() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.notes_title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.notes_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(text, { text = it.take(2000) }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 10, enabled = saved != null)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ Hub.saveNotes(text) }, enabled = saved != null && text != saved) { Text(stringResource(R.string.notes_save)) }
                OutlinedButton({ Hub.saveNotes("") }, enabled = saved != null && saved!!.isNotEmpty()) { Text(stringResource(R.string.notes_reset)) }
            }
        }
    }
}

/** The update tab: this app's version against the newest one the server knows: same, a newer one with a download button, or no answer. */
@Composable
private fun UpdateTab() {
    val v by Hub.version.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { Hub.checkLatest() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item { Text(stringResource(R.string.ver_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
    item {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.ver_installed, BuildConfig.VERSION_NAME), fontSize = 15.sp)
            v.latest?.let { Text(stringResource(R.string.ver_latest, it.name), fontSize = 15.sp) }
            val (text, color) = when {
                v.busy -> stringResource(R.string.ver_checking) to MaterialTheme.colorScheme.onSurfaceVariant
                v.failed -> stringResource(R.string.ver_failed) to PhoneColors.amber
                v.status == com.sharkaawy.carlauncher.shared.VersionStatus.UP_TO_DATE -> stringResource(R.string.ver_same) to PhoneColors.green
                v.status == com.sharkaawy.carlauncher.shared.VersionStatus.NEWER_AVAILABLE -> stringResource(R.string.ver_newer) to PhoneColors.amber
                v.status == com.sharkaawy.carlauncher.shared.VersionStatus.AHEAD -> stringResource(R.string.ver_ahead) to MaterialTheme.colorScheme.onSurfaceVariant
                else -> stringResource(R.string.ver_unknown) to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ Hub.checkLatest() }, enabled = !v.busy) { Text(stringResource(R.string.ver_check)) }
                val url = v.latest?.url
                if (v.status == com.sharkaawy.carlauncher.shared.VersionStatus.NEWER_AVAILABLE && !url.isNullOrBlank()) {
                    Button({ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { Text(stringResource(R.string.ver_update_now)) }
                }
            }
        }
    }
    }
    if (BuildConfig.OWNER_TOOLS) item { NotesEditor() }
    }
}

/** Picks the app's language: the phone's own, Arabic or English. The app restarts to apply it. */
@Composable
private fun LanguageRow() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ui", 0) }
    var lang by remember { mutableStateOf(prefs.getString("lang", "").orEmpty()) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.lang_title), Modifier.padding(end = 4.dp), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((code, label) in listOf("" to stringResource(R.string.lang_auto), "ar" to "العربية", "en" to "English")) {
            androidx.compose.material3.FilterChip(lang == code, {
                if (lang != code) {
                    lang = code
                    // saved at once (commit), then the whole app starts again so every text, notification and page is in the new language
                    prefs.edit().putString("lang", code).commit()
                    context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                        context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    }
                    Runtime.getRuntime().exit(0)
                }
            }, label = { Text(label) })
        }
    }
}


/** The first day of this month at 00:00, in ms. */
private fun monthStartMs(): Long = java.util.Calendar.getInstance().apply {
    set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
}.timeInMillis

// ---- The home page. Every card has the same build: a small icon in a tinted square and the title on top; inside, a grey label,
// ---- a big bold figure and a small unit beside it.

private val HomeGood: Color get() = PhoneColors.tone(Color(0xFF5FD39A))
private val HomeWarn: Color get() = PhoneColors.amber
private val HomeRed: Color get() = PhoneColors.red
private val HomeInk = Color(0xFF231A2E)
private val HomeLine: Color get() = PhoneColors.veil(0x17)
private val HomeWell: Color get() = if (PhoneLook.light) Color.White else Color(0x47090C1E)
private val HomeFill = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFFEDB777), Color(0xFFD98A5A)))

/** A card's head: the icon in its tinted square, the title, and "Details ›" when there is more. */
@Composable
private fun CardHead(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(28.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(9.dp)).background(Orange1.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(17.dp), tint = Orange1)
        }
        Text(title, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (action != null && onAction != null) Row(
            Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(action, fontSize = 12.sp, color = Orange1)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = Orange1)
        }
    }
}

/** A small rounded label: a duration, a speed, a date. */
@Composable
private fun Pill(text: String, color: Color = PhoneColors.muted(Color(0xFFD7D5EE)), bg: Color = PhoneColors.veil(0x14)) =
    Text(text, Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(9.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 11.sp, color = color, maxLines = 1)

/** A big figure with its unit small beside it, on one baseline. */
@Composable
private fun Figure(value: String, unit: String, size: androidx.compose.ui.unit.TextUnit, unitSize: androidx.compose.ui.unit.TextUnit = 12.sp) {
    Row {
        Text(value, Modifier.alignByBaseline(), fontSize = size, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Text(unit, Modifier.alignByBaseline(), fontSize = unitSize, fontWeight = FontWeight.SemiBold, color = PhoneColors.muted(Color(0xFFC9C7DF)), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** The main action: a filled orange button with dark text. */
@Composable
private fun FillButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp)
    Row(modifier.height(46.dp).clip(shape).background(HomeFill).clickable(onClick = onClick).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = HomeInk); Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HomeInk, maxLines = 1)
    }
}

/** A second action: a glass button with a light edge. */
@Composable
private fun GlassButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp)
    Row(modifier.height(46.dp).clip(shape).background(PhoneColors.veil(0x12)).border(1.dp, PhoneColors.veil(0x24), shape).clickable(onClick = onClick).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** On top of the home page: connected, not connected or connecting; a tap tries again. */
@Composable
private fun ConnChip() {
    val reachable by Hub.reachable.collectAsStateWithLifecycle()
    val c = when (reachable) { true -> HomeGood; false -> HomeWarn; null -> MaterialTheme.colorScheme.onSurfaceVariant }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(c.copy(alpha = 0.13f)).border(1.dp, c.copy(alpha = 0.4f), shape)
            .clickable(enabled = reachable != null) { Hub.ping(); Hub.syncCarSettings() }.padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(7.dp).background(c, androidx.compose.foundation.shape.CircleShape))
        Text(stringResource(when (reachable) { true -> R.string.home_state_on; false -> R.string.home_state_off; null -> R.string.home_state_connecting }), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1)
    }
}

/** "Your car now": the fuel gauge, the range, driving or parked, when the screen said so and its faults; then where is my car, send a place, refuel. */
@Composable
private fun HomeCarNow(onTab: (Int) -> Unit) {
    val now by Hub.carNow.collectAsStateWithLifecycle()
    val reachable by Hub.reachable.collectAsStateWithLifecycle()
    var sending by remember { mutableStateOf(false) }
    if (sending) SendPlaceDialog { sending = false }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val n = now
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FuelGauge(n?.fuelPct)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (n == null) {
                        Text(stringResource(R.string.home_now), fontSize = 12.sp, color = muted)
                        Text(stringResource(R.string.home_now_unknown), fontSize = 14.sp, color = muted)
                    } else {
                        Text(stringResource(R.string.home_range_label), fontSize = 11.sp, color = muted, maxLines = 1)
                        Figure(n.rangeKm?.toString() ?: "—", stringResource(R.string.unit_km), 38.sp, 15.sp)
                        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // not connected, connecting, driving now, or parked: what the screen says only while it is reached
                            val (label, c) = when (reachable) {
                                false -> R.string.home_state_off to HomeWarn
                                null -> R.string.home_state_connecting to muted
                                true -> if (n.moving) R.string.home_moving to HomeGood else R.string.home_car_parked to MaterialTheme.colorScheme.onSurface
                            }
                            Box(Modifier.size(8.dp).background(c, androidx.compose.foundation.shape.CircleShape))
                            Text(stringResource(label), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c)
                        }
                    }
                }
            }
            if (n != null) {
                Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(HomeLine))
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ago = android.text.format.DateUtils.getRelativeTimeSpanString(n.atMs, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
                    MetaItem(Icons.Rounded.Schedule, ago, muted, Modifier.weight(1f))
                    if (n.faults >= 0) {
                        Box(Modifier.width(1.dp).height(16.dp).background(HomeLine))
                        val ok = n.faults == 0
                        MetaItem(
                            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            if (ok) stringResource(R.string.home_faults_none) else stringResource(R.string.home_faults_n, n.faults),
                            if (ok) HomeGood else HomeRed, Modifier.weight(1f).padding(start = 12.dp),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FillButton(stringResource(R.string.car_find), Icons.Rounded.Place, Modifier.weight(1.35f)) { Hub.findCar() }
                GlassButton(stringResource(R.string.home_send_place), Icons.Rounded.NearMe, Modifier.weight(1f)) { sending = true }
                GlassButton(stringResource(R.string.home_refuel), Icons.Rounded.LocalGasStation, Modifier.weight(1f)) { onTab(14) }
            }
        }
    }
}

@Composable
private fun MetaItem(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, tint: Color, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(15.dp), tint = tint)
        Text(text, fontSize = 12.sp, color = PhoneColors.muted(Color(0xFFD8D6EE)), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** The fuel as a half-circle gauge, red at empty to green at full, the percentage inside; "Low" under it at a fifth or less. */
@Composable
private fun FuelGauge(pct: Float?) {
    val p = (pct ?: 0f).coerceIn(0f, 100f)
    val low = pct != null && p <= 20f
    Box(Modifier.width(136.dp).then(Modifier.heightIn(min = 100.dp)), contentAlignment = Alignment.TopCenter) {
        androidx.compose.foundation.Canvas(Modifier.size(width = 136.dp, height = 76.dp)) {
            val w = 11.dp.toPx()
            val d = size.width - w
            val tl = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
            val sz = androidx.compose.ui.geometry.Size(d, d)
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawArc(PhoneColors.veil(0x1F), 180f, 180f, false, tl, sz, style = stroke)
            if (pct != null && p > 0f) drawArc(
                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFFF6E6E), Color(0xFFFFB060), HomeGood)),
                180f, 180f * p / 100f, false, tl, sz, style = stroke,
            )
        }
        Column(Modifier.padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (pct == null) "—" else "${p.roundToInt()}%", fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
            Text(stringResource(R.string.home_fuel), fontSize = 10.sp, lineHeight = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (low) Box(Modifier.padding(top = 6.dp)) { Pill(stringResource(R.string.home_fuel_low), Color(0xFFFF8A65), Color(0x24FF8A65)) }
        }
    }
}

/**
 * One alert that needs the driver, the most urgent only: the screen cannot be reached, an overdue service, a newer version,
 * a car-log reminder (a document ending, a warranty). Nothing when all is well.
 */
@Composable
private fun HomeAlert(onTab: (Int) -> Unit) {
    val reachable by Hub.reachable.collectAsStateWithLifecycle()
    val data by Hub.maint.collectAsStateWithLifecycle()
    val log by GarageStore.data.collectAsStateWithLifecycle()
    val version by Hub.version.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()
    val ctx = LocalContext.current
    val overdue = com.sharkaawy.carlauncher.shared.MaintPlan.groups(data.rows, data.odo, now, null)
        .firstOrNull { it.state == com.sharkaawy.carlauncher.shared.MaintState.OVERDUE }?.rows
        ?.firstOrNull { (r, _) -> r.snoozedUntilMs <= now }
    when {
        reachable == false -> AlertCard(Icons.Rounded.WifiOff, stringResource(R.string.home_alert_off_t), stringResource(R.string.home_alert_off_s), HomeWarn, stringResource(R.string.home_retry)) { Hub.ping(); Hub.syncCarSettings() }
        overdue != null -> AlertCard(
            Icons.Rounded.Build, stringResource(maintName(overdue.first.id)) + " · " + stringResource(R.string.maint_overdue, maintParts(overdue.second)),
            stringResource(R.string.home_alert_maint_sub), HomeRed, null,
        ) { onTab(13) }
        version.status == com.sharkaawy.carlauncher.shared.VersionStatus.NEWER_AVAILABLE -> AlertCard(
            Icons.Rounded.SystemUpdate, stringResource(R.string.home_alert_update_t, version.latest?.name.orEmpty()), stringResource(R.string.home_alert_update_s), HomeGood, null,
        ) { onTab(6) }
        else -> {
            val r = com.sharkaawy.carlauncher.shared.Garage.reminders(log, now).firstOrNull() ?: return
            AlertCard(Icons.Rounded.NotificationsActive, reminderText(ctx, r), stringResource(R.string.home_alert_log_sub), HomeWarn, null) { onTab(14) }
        }
    }
}

/** An alert: a coloured edge on the start side, its icon, the words, and a button or an arrow. */
@Composable
private fun AlertCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, tone: Color, button: String?, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).clip(shape)
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(tone.copy(alpha = 0.13f), tone.copy(alpha = 0.06f))))
            .border(1.dp, tone.copy(alpha = 0.3f), shape).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(tone))
        Row(Modifier.weight(1f).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(tone.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = tone)
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(sub, fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (button != null) Text(
                button, Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(11.dp)).background(tone).padding(horizontal = 11.dp, vertical = 6.dp),
                fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = HomeInk, maxLines = 1,
            ) else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * This month in four squares (distance, litres per 100 km, fuel cost or litres, the car-log spending), each against the same days
 * of last month (red means more spent) with a small line of the month so far; on top, how far into the month we are.
 */
@Composable
private fun HomeMonth(onTab: (Int) -> Unit) {
    val trips by Hub.trips.collectAsStateWithLifecycle()
    val t = trips ?: return
    val minKm by Hub.minKm.collectAsStateWithLifecycle()
    val price by Hub.fuelPrice.collectAsStateWithLifecycle()
    val currency by Hub.currency.collectAsStateWithLifecycle()
    val log by GarageStore.data.collectAsStateWithLifecycle()
    val shown = remember(t, minKm) { TripsCsv.withoutTiny(t.trips, minKm) }
    val today = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
    val thisMonth = today.take(7)
    val lastMonth = remember(today) { com.sharkaawy.carlauncher.shared.Days.text(com.sharkaawy.carlauncher.shared.Days.plusMonths(com.sharkaawy.carlauncher.shared.Days.of(today) ?: 0L, -1)).take(7) }
    val dayOfMonth = today.drop(8).take(2)
    val day = dayOfMonth.toIntOrNull() ?: 1
    val monthDays = remember { java.util.Calendar.getInstance().getActualMaximum(java.util.Calendar.DAY_OF_MONTH) }
    val cur = remember(shown, thisMonth) { shown.filter { it.start.startsWith(thisMonth) } }
    // The same days of last month, so the middle of a month is not set against a whole one.
    val prev = remember(shown, lastMonth, dayOfMonth) { shown.filter { it.start.startsWith(lastMonth) && it.day.drop(8).take(2) <= dayOfMonth } }
    fun dayOf(p: com.sharkaawy.carlauncher.shared.PhoneTrip) = p.day.drop(8).take(2).toIntOrNull() ?: 0
    fun km(l: List<com.sharkaawy.carlauncher.shared.PhoneTrip>) = l.sumOf { it.km.toDouble() }.toFloat()
    fun liters(l: List<com.sharkaawy.carlauncher.shared.PhoneTrip>) = l.sumOf { (it.liters ?: 0f).toDouble() }.toFloat()
    fun l100(l: List<com.sharkaawy.carlauncher.shared.PhoneTrip>): Float? {
        val withFuel = l.filter { it.liters != null && it.km > 0f }
        val k = km(withFuel); return if (k < 1f) null else liters(withFuel) / k * 100f
    }
    val kmDays = cur.map { dayOf(it) to it.km }
    val fuelDays = cur.filter { it.liters != null && it.km > 0f }
    val literDays = cur.mapNotNull { p -> p.liters?.let { dayOf(p) to it } }
    // the car log this month and on the same days of last month
    val monthStart = remember { monthStartMs() }
    val prevStart = remember(monthStart) { java.util.Calendar.getInstance().apply { timeInMillis = monthStart; add(java.util.Calendar.MONTH, -1) }.timeInMillis }
    val nowMs = System.currentTimeMillis()
    val spentRows = log.entries.filter { it.ts >= monthStart }
    val spent = com.sharkaawy.carlauncher.shared.Garage.total(spentRows).toFloat()
    val spentBefore = com.sharkaawy.carlauncher.shared.Garage.total(log.entries.filter { it.ts >= prevStart && it.ts < prevStart + (nowMs - monthStart) }).toFloat()
    val spentDays = spentRows.map { e -> java.util.Calendar.getInstance().apply { timeInMillis = e.ts }.get(java.util.Calendar.DAY_OF_MONTH) to com.sharkaawy.carlauncher.shared.Garage.total(listOf(e)).toFloat() }
    val money = curSign(currency.ifBlank { stringResource(R.string.garage_cur_default) })
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardHead(Icons.Rounded.CalendarMonth, stringResource(R.string.home_month), stringResource(R.string.home_details)) { onTab(3) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.home_month_vs2), Modifier.weight(1f), fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.width(110.dp)) {
                    Text(stringResource(R.string.home_day_of, day, monthDays), fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp)).background(PhoneColors.veil(0x1F))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(day.toFloat() / monthDays).background(Orange1))
                    }
                }
            }
            val c = TripsCsv.cost(liters(cur), price)
            val kmNow = km(cur)
            val l = l100(cur)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Kpi(Icons.Rounded.Straighten, stringResource(R.string.home_k_km), fmt1(kmNow).removeSuffix(".0"), stringResource(R.string.unit_km),
                    com.sharkaawy.carlauncher.shared.HomeFigures.changePct(kmNow, km(prev)), com.sharkaawy.carlauncher.shared.HomeFigures.running(kmDays, day), Modifier.weight(1f))
                Kpi(Icons.Rounded.WaterDrop, stringResource(R.string.home_k_l100), l?.let { fmt1(it) } ?: "—", stringResource(R.string.home_m_l100),
                    com.sharkaawy.carlauncher.shared.HomeFigures.changePct(l ?: 0f, l100(prev) ?: 0f),
                    com.sharkaawy.carlauncher.shared.HomeFigures.runningL100(fuelDays.map { dayOf(it) to it.km }, fuelDays.map { dayOf(it) to (it.liters ?: 0f) }, day), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (c != null) Kpi(Icons.Rounded.LocalGasStation, stringResource(R.string.home_k_fuel), String.format(java.util.Locale.US, "%.2f", c), money,
                    com.sharkaawy.carlauncher.shared.HomeFigures.changePct(c, TripsCsv.cost(liters(prev), price) ?: 0f),
                    com.sharkaawy.carlauncher.shared.HomeFigures.running(literDays.map { (d, v) -> d to (TripsCsv.cost(v, price) ?: 0f) }, day), Modifier.weight(1f))
                else Kpi(Icons.Rounded.LocalGasStation, stringResource(R.string.home_k_fuel), fmt1(liters(cur)), stringResource(R.string.home_m_liters),
                    com.sharkaawy.carlauncher.shared.HomeFigures.changePct(liters(cur), liters(prev)), com.sharkaawy.carlauncher.shared.HomeFigures.running(literDays, day), Modifier.weight(1f))
                Kpi(Icons.Rounded.AccountBalanceWallet, stringResource(R.string.home_k_spent), String.format(java.util.Locale.US, "%.2f", spent), money,
                    com.sharkaawy.carlauncher.shared.HomeFigures.changePct(spent, spentBefore), com.sharkaawy.carlauncher.shared.HomeFigures.running(spentDays, day), Modifier.weight(1f).clickable { onTab(14) })
            }
        }
    }
}

/** One square of "this month": icon and name, the figure, the change against last month and the month's small line. */
@Composable
private fun Kpi(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, unit: String, change: Int?, series: List<Float>, modifier: Modifier) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.clip(shape).background(HomeWell).border(1.dp, HomeLine, shape).padding(horizontal = 12.dp, vertical = 11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(14.dp), tint = muted)
            Text(label, fontSize = 11.sp, color = muted, maxLines = 1)
        }
        Box(Modifier.padding(top = 4.dp)) { Figure(value, unit, 22.sp, 11.sp) }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val tone = when { change == null || change == 0 -> muted; change > 0 -> HomeRed; else -> HomeGood }
            // no pill when there is nothing to set it against (nothing on the same days of last month)
            if (change != null) Text(
                when { change > 0 -> "▲ $change%"; change < 0 -> "▼ ${-change}%"; else -> "= 0%" },
                Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(9.dp)).background(tone.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 1.dp),
                fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = tone, maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (com.sharkaawy.carlauncher.shared.HomeFigures.drawable(series)) Sparkline(series, if (change != null && change < 0) HomeGood else Orange1, Modifier.size(width = 58.dp, height = 20.dp))
        }
    }
}

/** A small line of a month so far (oldest day on the left). */
@Composable
private fun Sparkline(points: List<Float>, color: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val min = points.minOrNull() ?: 0f
        val span = ((points.maxOrNull() ?: 0f) - min).takeIf { it > 0f } ?: 1f
        val pad = 2.dp.toPx()
        val path = androidx.compose.ui.graphics.Path()
        points.forEachIndexed { i, v ->
            val x = size.width * i / (points.size - 1)
            val y = size.height - pad - (size.height - 2 * pad) * (v - min) / span
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** The last trip and the next service side by side (one alone takes the whole width). */
@Composable
private fun HomeTripAndService(onTab: (Int) -> Unit) {
    val trips by Hub.trips.collectAsStateWithLifecycle()
    val minKm by Hub.minKm.collectAsStateWithLifecycle()
    val data by Hub.maint.collectAsStateWithLifecycle()
    val last = remember(trips, minKm) { TripsCsv.withoutTiny(trips?.trips.orEmpty(), minKm).maxByOrNull { it.start } }
    val now = System.currentTimeMillis()
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
    val kmDay = remember(trips, today) { com.sharkaawy.carlauncher.shared.MaintPlan.kmPerDay(trips?.trips.orEmpty(), today) }
    val groups = com.sharkaawy.carlauncher.shared.MaintPlan.groups(data.rows, data.odo, now, kmDay)
    val g = groups.firstOrNull { it.state == com.sharkaawy.carlauncher.shared.MaintState.SOON && it.rows.isNotEmpty() }
        ?: groups.firstOrNull { it.state == com.sharkaawy.carlauncher.shared.MaintState.OK && it.rows.isNotEmpty() }
    if (last == null && g == null) return
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (last != null) TripMini(last, Modifier.weight(1f).fillMaxHeight())
        if (g != null) {
            val (r, st) = g.rows.first()
            val eta = com.sharkaawy.carlauncher.shared.MaintPlan.etaDays(st, kmDay)
            ServiceMini(
                stringResource(maintName(r.id)), com.sharkaawy.carlauncher.shared.MaintPlan.progress(r, data.odo, now) ?: 0f, maintColor(st.state),
                stringResource(R.string.maint_left, maintParts(st)), eta?.let { maintDay(now + it * 86_400_000L) }, Modifier.weight(1f).fillMaxHeight(),
            ) { onTab(13) }
        }
    }
}

/** The newest trip: a line from its start to its end with the two times, the distance, the minutes, the speed, the score and the cost; a tap opens its route. */
@Composable
private fun TripMini(last: com.sharkaawy.carlauncher.shared.PhoneTrip, modifier: Modifier) {
    val price by Hub.fuelPrice.collectAsStateWithLifecycle()
    val currency by Hub.currency.collectAsStateWithLifecycle()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(modifier.clickable { Hub.openTripRoute(last) }) {
        Column(Modifier.padding(14.dp)) {
            CardHead(Icons.Rounded.Route, stringResource(R.string.home_last_trip))
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).border(2.dp, Orange1, androidx.compose.foundation.shape.CircleShape))
                androidx.compose.foundation.Canvas(Modifier.weight(1f).height(2.dp).padding(horizontal = 4.dp)) {
                    drawLine(Orange1.copy(alpha = 0.55f), androidx.compose.ui.geometry.Offset(0f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
                        strokeWidth = 2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                }
                Box(Modifier.size(9.dp).background(Orange1, androidx.compose.foundation.shape.CircleShape))
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(last.start.drop(11).take(5), fontSize = 11.sp, color = muted)
                Spacer(Modifier.weight(1f))
                Text(last.end.drop(11).take(5), fontSize = 11.sp, color = muted)
            }
            Box(Modifier.padding(top = 8.dp)) { Figure(fmt1(last.km).removeSuffix(".0"), stringResource(R.string.unit_km), 22.sp) }
            Spacer(Modifier.height(8.dp))
            ChipFlow {
                Pill(stringResource(R.string.home_trip_min, last.minutes))
                Pill(stringResource(R.string.home_trip_kmh, last.avgKmh))
                last.ecoScore?.let { e -> val c = ecoColor(e); Pill(stringResource(R.string.home_eco, e), c, c.copy(alpha = 0.16f)) }
                TripsCsv.cost(last.liters, price)?.let { Pill(String.format(java.util.Locale.US, "%.2f", it) + " " + curSign(currency.ifBlank { stringResource(R.string.garage_cur_default) })) }
            }
        }
    }
}

/** The service coming next: a ring of how much of its interval is used, its name, what is left and the expected day. */
@Composable
private fun ServiceMini(name: String, used: Float, tone: Color, left: String, eta: String?, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(14.dp)) {
            CardHead(Icons.Rounded.Build, stringResource(R.string.home_maint))
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val w = 6.dp.toPx()
                        val tl = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                        val sz = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                        drawArc(PhoneColors.veil(0x1F), 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                        drawArc(tone, -90f, 360f * used.coerceIn(0f, 1f), false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                    Text("${(used.coerceIn(0f, 1f) * 100).roundToInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.home_next), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                }
            }
            Spacer(Modifier.height(10.dp))
            ChipFlow { Pill(left); eta?.let { Pill(it) } }
        }
    }
}

/** The pages opened most, as four tinted squares. */
@Composable
private fun HomeShortcuts(onTab: (Int) -> Unit) {
    val items = listOf(
        Triple(Icons.Rounded.Luggage, R.string.tab_travel, 19) to Color(0xFF9EC3FF),
        Triple(Icons.Rounded.ReceiptLong, R.string.home_sc_log, 14) to Color(0xFF7FE0AE),
        Triple(Icons.Rounded.Build, R.string.home_sc_maint, 13) to Color(0xFFEDB777),
        Triple(Icons.Rounded.Route, R.string.home_sc_trips, 3) to Color(0xFFCFA6FF),
    )
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { (it, tint) ->
            Column(Modifier.weight(1f).clip(shape).clickable { onTab(it.third) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(shape).background(tint.copy(alpha = 0.13f)).border(1.dp, HomeLine, shape), contentAlignment = Alignment.Center) {
                    Icon(it.first, null, Modifier.size(24.dp), tint = PhoneColors.tone(tint))
                }
                Text(stringResource(it.second), Modifier.padding(top = 6.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

/** The licence, only when it needs a step: the trial (its days as segments, the ones left coloured), a grace period, a year near its end, or not activated. */
@Composable
private fun HomeLicence(onTab: (Int) -> Unit) {
    val device by Hub.device.collectAsStateWithLifecycle()
    val d = device ?: return
    val S = com.sharkaawy.carlauncher.shared.DeviceStatus
    val title: String; val tone: Color; var segs = -1
    when {
        d.status == S.LICENSED && d.graceDaysLeft >= 0 -> {
            title = stringResource(if (d.graceReason == "revoked") R.string.home_lic_revoked else R.string.home_lic_expired) + " · " + stringResource(R.string.home_lic_days, d.graceDaysLeft); tone = HomeRed
        }
        d.status == S.LICENSED && d.expiresMs > 0 -> {
            val left = ((d.expiresMs - System.currentTimeMillis()) / 86_400_000L + 1).toInt().coerceAtLeast(0)
            if (left > 30) return
            title = stringResource(R.string.home_licensed) + " · " + stringResource(R.string.home_lic_days, left); tone = HomeWarn
        }
        d.status == S.LICENSED || d.status == S.OPEN -> return
        d.status == S.TRIAL -> { title = stringResource(R.string.home_trial_line, d.daysLeft); tone = HomeWarn; segs = d.daysLeft }
        else -> { title = stringResource(R.string.lic_badge_off); tone = HomeWarn }
    }
    Card(Modifier.fillMaxWidth().clickable { onTab(5) }) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(tone.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Shield, null, Modifier.size(20.dp), tint = tone)
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                if (segs >= 0) {
                    val all = com.sharkaawy.carlauncher.shared.LicenceGate.TRIAL_DAYS
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(all) { i ->
                            Box(Modifier.size(width = 18.dp, height = 5.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(3.dp)).background(if (i >= all - segs) tone else PhoneColors.veil(0x24)))
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.home_activate),
                Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(HomeFill).padding(horizontal = 13.dp, vertical = 8.dp),
                fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = HomeInk, maxLines = 1,
            )
        }
    }
}

/**
 * The home page, most useful first: how the car stands now (fuel, range, driving or parked, with quick actions), one important alert,
 * this month against the same days last month, the last trip, the next service, then the other pages in small cards.
 */
@Composable
private fun HomeTab(onTab: (Int) -> Unit) {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val licensed by Hub.licensed.collectAsStateWithLifecycle()
    val u = unit
    // The connection is checked quietly every 20 seconds while the home page is open, and the car's state is read every minute.
    LaunchedEffect(u?.host) { while (unit != null) { kotlinx.coroutines.delay(20_000); Hub.ping(silent = true) } }
    // ... and the service list too, so a change made on the screen shows here within a minute.
    LaunchedEffect(u?.host) { while (unit != null) { Hub.syncMaintenance(); Hub.syncCarSettings(); kotlinx.coroutines.delay(60_000) } }
    val trips by Hub.trips.collectAsStateWithLifecycle()
    LaunchedEffect(u?.host, licensed) { if (u != null && licensed && trips == null) Hub.loadTripsFromUnit() }
    val ctx = LocalContext.current
    remember { RoadTripStore.ensure(ctx); 0 }
    val roadOn = RoadTripStore.trips.collectAsStateWithLifecycle().value.any { it.active }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (u == null) {
            item { Text(stringResource(R.string.unit_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            item { PairingCard() }
        } else {
            item { HomeCarNow(onTab) }
            if (roadOn) item { HomeRoadTrip(onTab) }
            item { HomeJourney() }
            item { HomeAlert(onTab) }
            item { HomeMonth(onTab) }
            item { HomeTripAndService(onTab) }
            item { HomeShortcuts(onTab) }
            item { HomeLicence(onTab) }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/** Sending a place to the screen: a pasted map link or coordinates, or the way to share it straight from the maps app. */
@Composable
private fun SendPlaceDialog(onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.home_send_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.home_send_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.home_send_field)) })
                TextButton({
                    val maps = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(maps) }
                    onClose()
                }) { Text(stringResource(R.string.home_open_maps)) }
            }
        },
        confirmButton = { Button({ Hub.sendDestination(text.trim()); onClose() }, enabled = text.isNotBlank()) { Text(stringResource(R.string.home_send_go)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.lic_cancel)) } },
    )
}

/** Finding a unit on the Wi-Fi, or typing its address and the PIN it shows. */
/** Opens Google's QR scanner and pairs with the unit whose code is read (address and PIN in one). */
private fun scanToPair(ctx: android.content.Context) {
    val options = com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE).build()
    runCatching {
        com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(ctx, options).startScan()
            .addOnSuccessListener { code ->
                val t = com.sharkaawy.carlauncher.shared.PairQr.parse(code.rawValue.orEmpty())
                if (t == null) Hub.say(Msg(R.string.unit_qr_wrong)) else Hub.pair("${t.host}:${t.port}", t.pin)
            }
            .addOnFailureListener { Hub.say(Msg(R.string.unit_qr_failed)) }
    }.onFailure { Hub.say(Msg(R.string.unit_qr_failed)) }
}

@Composable
private fun PairingCard() {
    val found by Hub.found.collectAsStateWithLifecycle()
    var address by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The quickest way: the code on the unit's "Phone and data" page holds its address and PIN.
        Button({ scanToPair(ctx) }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.unit_scan_qr), fontSize = 17.sp) }
        Text(stringResource(R.string.unit_scan_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.unit_search), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.unit_found), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (found.isEmpty()) Text(stringResource(R.string.unit_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        found.forEach { f ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(f.serviceName.removePrefix("CarLauncher-"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("${f.host}:${f.port}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton({ address = "${f.host}:${f.port}" }) { Text(stringResource(R.string.unit_pair)) }
                }
            }
        }
        Text(stringResource(R.string.unit_manual), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.unit_address)) })
        OutlinedTextField(
            pin, { if (it.length <= 4) pin = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.unit_pin)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        Button({ Hub.pair(address, pin) }, enabled = address.isNotBlank() && pin.length == 4) { Text(stringResource(R.string.unit_pair)) }
    }
}

/** Everything that is a setting: the language, the paired unit, the account and the app's version. */
@Composable
private fun SettingsTab(onTab: (Int) -> Unit) {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val reachable by Hub.reachable.collectAsStateWithLifecycle()
    val account by Hub.account.collectAsStateWithLifecycle()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SettingsSection(stringResource(R.string.lang_title)) { LanguageRow() } }
        item {
            SettingsSection(stringResource(R.string.tab_look)) {
                Text(stringResource(R.string.look_open), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PhoneLook.Accents.forEachIndexed { i, c -> Box(Modifier.size(if (i == PhoneLook.accentIndex) 22.dp else 16.dp).background(c, androidx.compose.foundation.shape.CircleShape)) }
                }
                OutlinedButton({ onTab(21) }) { Text(stringResource(R.string.tab_look)) }
            }
        }
        item {
            SettingsSection(stringResource(R.string.phone_bg_title)) {
                val ctx = LocalContext.current
                Text(stringResource(R.string.phone_bg_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(!PhoneLook.light, { PhoneLook.setLight(ctx, false) }, label = { Text(stringResource(R.string.phone_bg_unit)) })
                    androidx.compose.material3.FilterChip(PhoneLook.light, { PhoneLook.setLight(ctx, true) }, label = { Text(stringResource(R.string.phone_bg_white)) })
                }
            }
        }
        item { SettingsSection(stringResource(R.string.colour_title)) { ColourSettings() } }
        item { SettingsSection(stringResource(R.string.carnotes_title)) { CarNotesSettings() } }
        item {
            SettingsSection(stringResource(R.string.settings_unit)) {
                val u = unit
                if (u == null) {
                    Text(stringResource(R.string.settings_no_unit), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton({ onTab(0) }) { Text(stringResource(R.string.unit_pair)) }
                } else {
                    Text(stringResource(R.string.unit_connected, u.name), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("${u.host}:${u.port}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        stringResource(when (reachable) { true -> R.string.unit_reachable; false -> R.string.home_offline; null -> R.string.unit_checking }),
                        fontSize = 14.sp, color = if (reachable == false) PhoneColors.amber else PhoneColors.green,
                    )
                    Text(stringResource(R.string.nav_share_hint, stringResource(R.string.app_name)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ Hub.ping() }) { Text(stringResource(R.string.files_refresh)) }
                        TextButton({ Hub.forget() }) { Text(stringResource(R.string.unit_forget)) }
                    }
                    ScreenshotButton()
                }
            }
        }
        if (!BuildConfig.OWNER_TOOLS) item {
            SettingsSection(stringResource(R.string.acct_title)) {
                val name = account.user
                if (name == null) {
                    Text(stringResource(R.string.settings_no_account), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton({ onTab(5) }) { Text(stringResource(R.string.acct_login)) }
                } else {
                    Text(stringResource(R.string.acct_signed_in, name), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    TextButton({ Hub.logout() }) { Text(stringResource(R.string.acct_logout)) }
                }
            }
        }
        item {
            // pictures and files of the chat kept on this phone
            SettingsSection(stringResource(R.string.chat_file_local_title)) {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val arrived by ChatFileStore.arrived.collectAsStateWithLifecycle()
                var ask by remember { mutableStateOf(false) }
                val used by androidx.compose.runtime.produceState(0L, arrived) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatFileStore.usedBytes(ctx) } }
                Text(stringResource(R.string.chat_file_local_use, ChatFileStore.sizeText(used)), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (used > 0) TextButton({ ask = true }) { Text(stringResource(R.string.chat_file_clear)) }
                if (ask) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { ask = false },
                    text = { Text(stringResource(R.string.chat_file_clear_ask)) },
                    confirmButton = { TextButton({ ask = false; ChatFileStore.clear(ctx) }) { Text(stringResource(R.string.chat_file_clear)) } },
                    dismissButton = { TextButton({ ask = false }) { Text(stringResource(android.R.string.cancel)) } },
                )
            }
        }
        item {
            SettingsSection(stringResource(R.string.settings_about)) {
                Text(stringResource(R.string.app_name) + " " + BuildConfig.VERSION_NAME, fontSize = 15.sp)
                OutlinedButton({ onTab(6) }) { Text(stringResource(R.string.settings_updates_open)) }
            }
        }
    }
}

/** The odometer start, the tank and the fuel price: edited here or on the unit, the same on both. */
@Composable
internal fun CarSettingsBox() {
    val cs by Hub.carSet.collectAsStateWithLifecycle()
    var odo by remember { mutableStateOf(cs.odoStart?.let { it.toLong().toString() } ?: "") }
    var tank by remember { mutableStateOf(cs.tank?.toString() ?: "") }
    // Values that arrive from the unit fill the boxes unless they are being typed in.
    var odoEdited by remember { mutableStateOf(false) }
    var tankEdited by remember { mutableStateOf(false) }
    LaunchedEffect(cs.odoStart) { if (!odoEdited) odo = cs.odoStart?.let { it.toLong().toString() } ?: "" }
    LaunchedEffect(cs.tank) { if (!tankEdited) tank = cs.tank?.toString() ?: "" }
    OutlinedTextField(
        odo, { odo = it.filter { c -> c.isDigit() }.take(7); odoEdited = true; Hub.setOdoStart(odo) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.car_odo_start)) }, suffix = { Text(stringResource(R.string.unit_km)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    val s = cs.odoStart; val n = cs.odoNow
    Text(
        if (s != null && n != null) stringResource(R.string.car_odo_hint, (n - s).toLong(), n.toLong()) else stringResource(R.string.car_odo_unknown),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        tank, { tank = it.filter { c -> c.isDigit() }.take(3); tankEdited = true; Hub.setTank(tank) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.car_tank)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    PriceCard()
    Text(stringResource(R.string.car_settings_sync), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun FilesTab() {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val items by Hub.items.collectAsStateWithLifecycle()
    val loading by Hub.loading.collectAsStateWithLifecycle()
    val active by Hub.active.collectAsStateWithLifecycle()
    val history by Hub.history.collectAsStateWithLifecycle()
    val fromScreen = history.filter { it.direction == Direction.RECEIVED && it.ok }.take(8)
    val dateFmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) Hub.send(uris) }
    LaunchedEffect(unit?.host) { if (unit != null) Hub.refreshItems() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button({ if (unit == null) Hub.send(emptyList()) else pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.files_send), fontSize = 18.sp)
            }
        }
        if (unit == null) item { Text(stringResource(R.string.files_not_paired), color = PhoneColors.amber) }
        if (active.isNotEmpty()) {
            item { Text(stringResource(R.string.files_active), fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
            items(active, key = { it.id }) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text((if (a.up) "⬆ " else "⬇ ") + a.name, maxLines = 1)
                        LinearProgressIndicator(progress = { if (a.total > 0) (a.done.toFloat() / a.total).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                        Text(TransferLog.size(a.done) + if (a.total > 0) " / " + TransferLog.size(a.total) else "", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        // What the screen sent to this phone: it arrives by itself while the app is open (saved in Download/CarLauncher); this list shows it.
        item {
            Text(stringResource(R.string.files_from_screen), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.files_from_screen_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (fromScreen.isEmpty()) item { Text(stringResource(R.string.files_from_screen_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(fromScreen, key = { "r${it.timeMs}-${it.name}" }) { e ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("⬇ " + e.name, maxLines = 2)
                    Text("${dateFmt.format(Date(e.timeMs))} · ${TransferLog.size(e.bytes)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.files_on_unit), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                TextButton({ Hub.refreshItems() }, enabled = unit != null) { Text(stringResource(R.string.files_refresh)) }
            }
        }
        if (loading) item { Text(stringResource(R.string.files_loading), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else if (items.isEmpty() && unit != null) item { Text(stringResource(R.string.files_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        for ((group, label) in listOf(Protocol.GROUP_EXPORT to R.string.group_export, Protocol.GROUP_VIDEOS to R.string.group_videos, Protocol.GROUP_FILES to R.string.group_files)) {
            val inGroup = items.filter { it.group == group }
            if (inGroup.isEmpty()) continue
            item { Text(stringResource(label), fontSize = 15.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
            items(inGroup, key = { it.id }) { ItemRow(it) }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun ItemRow(item: UnitItem) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.name, fontSize = 16.sp, maxLines = 2)
            if (item.size >= 0) Text(TransferLog.size(item.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isAudioName(item.name)) TextButton({ Hub.playOnUnit(item) }) { Text(stringResource(R.string.player_play_here)) }
        OutlinedButton({ Hub.download(item) }) { Text(stringResource(R.string.files_download)) }
    }
    HorizontalDivider()
}

@Composable
private fun LogTab(context: android.content.Context) {
    val history by Hub.history.collectAsStateWithLifecycle()
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val arabic = java.util.Locale.getDefault().language == "ar"
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text(stringResource(R.string.log_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, TransferLog.toText(history, arabic))
                    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, enabled = history.isNotEmpty()) { Text(stringResource(R.string.log_share)) }
                TextButton({ Hub.clearHistory() }, enabled = history.isNotEmpty()) { Text(stringResource(R.string.log_clear)) }
            }
        }
        if (history.isEmpty()) item { Text(stringResource(R.string.log_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(history, key = { "${it.timeMs}-${it.name}-${it.direction}" }) { e ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val dir = stringResource(if (e.direction == Direction.SENT) R.string.dir_sent else R.string.dir_received)
                Text((if (e.direction == Direction.SENT) "⬆ " else "⬇ ") + e.name + if (e.ok) "" else "  ✗ ${e.note}", fontSize = 16.sp, maxLines = 2, color = if (e.ok) Color.Unspecified else PhoneColors.amber)
                Text("$dir · ${format.format(Date(e.timeMs))} · ${TransferLog.size(e.bytes)} · ${e.peer}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
    }
}

private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "amr", "3gp")

/** Audio files the unit's player can play (the same list the unit uses). */
internal fun isAudioName(name: String) = name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

/**
 * The unit's audio player as a remote: what is playing and its controls, a link to play there (a direct audio address or a radio),
 * and songs from this phone that are sent and start playing at once.
 */
@Composable
internal fun ScreenRemote() {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val now by Hub.now.collectAsStateWithLifecycle()
    var link by remember { mutableStateOf("") }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) Hub.send(uris, play = true) }
    // The unit is asked what is playing every couple of seconds while this page is open.
    LaunchedEffect(unit?.host) { while (unit != null) { Hub.refreshNow(); kotlinx.coroutines.delay(2000) } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (unit == null) item { Text(stringResource(R.string.files_not_paired), color = PhoneColors.amber) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val n = now
                    if (n == null || !n.active) {
                        Text(stringResource(if (unit == null || n == null) R.string.player_unreachable else R.string.player_idle), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(n.title.ifEmpty { "-" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                        if (n.artist.isNotEmpty()) Text(n.artist, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        if (n.durationMs > 0) {
                            androidx.compose.material3.Slider(
                                value = dragging ?: (n.positionMs.toFloat() / n.durationMs).coerceIn(0f, 1f),
                                onValueChange = { dragging = it },
                                onValueChangeFinished = { dragging?.let { Hub.control("seek", (it * n.durationMs).toLong()) }; dragging = null },
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(clock(dragging?.let { (it * n.durationMs).toLong() } ?: n.positionMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(clock(n.durationMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        OutlinedButton({ Hub.control("prev") }, enabled = unit != null) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_prev)) }
                        Button({ Hub.control("toggle") }, enabled = unit != null) {
                            Icon(if (now?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.player_toggle))
                        }
                        OutlinedButton({ Hub.control("next") }, enabled = unit != null) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next)) }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.player_link), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.player_link_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.player_link_label)) })
                    Button({ Hub.playLink(link) }, enabled = unit != null && link.isNotBlank()) { Text(stringResource(R.string.player_link_play)) }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.player_phone), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.player_phone_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({ pick.launch(arrayOf("audio/*")) }, enabled = unit != null) { Text(stringResource(R.string.player_phone_pick)) }
                }
            }
        }
    }
}

internal fun clock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/**
 * The trips page: a period (week, month, year, all) with arrows to go back, the distance in one big figure over a bar a day,
 * three figures against the period before, findings worked out from the trips, then the trips day by day (short ones folded away).
 */
@Composable
private fun TripsTab() {
    val V = com.sharkaawy.carlauncher.shared.TripsView
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val data by Hub.trips.collectAsStateWithLifecycle()
    val loading by Hub.tripsLoading.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) Hub.openTripsFile(uri) }
    val minKm by Hub.minKm.collectAsStateWithLifecycle()
    var showSettings by remember { mutableStateOf(false) }
    if (showSettings) TripsSettingsDialog(onOpenFile = {
        runCatching { pick.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "*/*")) }
    }) { showSettings = false }
    val price by Hub.fuelPrice.collectAsStateWithLifecycle()
    val currency by Hub.currency.collectAsStateWithLifecycle()
    var period by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(V.MONTH) }
    var back by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var openMonths by remember { mutableStateOf<Set<String>?>(null) }
    val todayText = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
    val today = remember(todayText) { com.sharkaawy.carlauncher.shared.Days.of(todayText) ?: 0L }
    val all = data?.trips.orEmpty()
    val shown = remember(all, minKm) { TripsCsv.withoutTiny(all, minKm) }
    val range = remember(period, back, today) { V.range(period, today, back) }
    val cmp = remember(period, back, today) { V.compareRange(period, today, back) }
    val cur = remember(shown, range) { V.inRange(shown, range) }
    val prev = remember(shown, cmp) { if (cmp == null) emptyList() else V.inRange(shown, cmp) }
    val inPeriodAll = remember(all, range) { V.inRange(all, range) }
    val bars = remember(shown, cur, period, range, today) { V.bars(if (period == V.ALL) shown else cur, period, range, today) }
    val insights = remember(cur, prev) { V.insights(cur, prev) }
    // Opening the tab with a unit paired loads the latest trips by itself, once.
    LaunchedEffect(unit?.host) { if (unit != null && data == null) Hub.loadTripsFromUnit() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.weight(1f).background(PhoneColors.veil(0x14), androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(4.dp)) {
                    listOf(R.string.trips_p_week, R.string.trips_p_month, R.string.trips_p_year, R.string.trips_p_all).forEachIndexed { i, r ->
                        val on = period == i
                        Box(
                            Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .background(if (on) Orange1 else Color.Transparent).clickable { period = i; back = 0; openMonths = null }.padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(r), fontSize = 13.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) Color(0xFF2A1A10) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                IconButton({ Hub.loadTripsFromUnit() }, enabled = !loading && unit != null) { Icon(Icons.Rounded.Refresh, stringResource(R.string.trips_from_unit)) }
                IconButton({ showSettings = true }) { Icon(Icons.Rounded.Tune, stringResource(R.string.trips_settings_title)) }
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))) }
        if (unit == null && data == null) item { Text(stringResource(R.string.files_not_paired), color = PhoneColors.amber) }
        if (data == null) {
            if (!loading) item { Text(stringResource(R.string.trips_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@LazyColumn
        }
        item {
            TripsHero(period, back, range, cur, prev, bars, price, currency, onBack = { back++; openMonths = null }, onNewer = { if (back > 0) back--; openMonths = null })
        }
        if (insights.isNotEmpty()) item { TripInsights(insights) }
        if (period == V.WEEK || period == V.MONTH) {
            val days = TripsCsv.byDay(inPeriodAll)
            if (days.isEmpty()) item { Text(stringResource(R.string.trips_none_period), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            days.forEach { d -> item(key = "d" + d.day) { TripDay(d, minKm, today, price, currency) } }
        } else {
            val months = TripsCsv.byMonth(cur)
            val openNow = openMonths ?: setOfNotNull(months.firstOrNull()?.month)
            if (months.isNotEmpty()) item { SectionTitle(stringResource(R.string.trips_months)) }
            for (m in months) {
                val isOpen = m.month in openNow
                item(key = "m" + m.month) {
                    Card(Modifier.fillMaxWidth().clickable { openMonths = if (isOpen) openNow - m.month else openNow + m.month }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(monthTitle(m.month), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    androidx.compose.ui.res.pluralStringResource(R.plurals.trips_n, m.trips, m.trips) + "  ·  " + stringResource(R.string.trips_row_km, fmt1(m.km)) +
                                        "  ·  " + fmt1(m.liters) + " " + stringResource(R.string.home_m_liters) + costSuffix(TripsCsv.cost(m.liters, price), currency),
                                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(if (isOpen) "▲" else "▼", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (isOpen) TripsCsv.byDay(inPeriodAll.filter { it.start.startsWith(m.month) }).forEach { d ->
                    item(key = "d" + d.day) { TripDay(d, minKm, today, price, currency) }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

/** A day number as text in the phone's language, e.g. "السبت 19 ديسمبر". */
private fun dayText(e: Long, pattern: String): String {
    val (y, m, d) = com.sharkaawy.carlauncher.shared.Days.ymd(e)
    val c = java.util.Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0) }
    return java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(c.time)
}

/** The period's name, its distance, the trips and hours, the bars, and the three figures against the period before. */
@Composable
private fun TripsHero(
    period: Int, back: Int, range: com.sharkaawy.carlauncher.shared.DayRange?,
    cur: List<com.sharkaawy.carlauncher.shared.PhoneTrip>, prev: List<com.sharkaawy.carlauncher.shared.PhoneTrip>,
    bars: com.sharkaawy.carlauncher.shared.TripBars, price: Float?, currency: String, onBack: () -> Unit, onNewer: () -> Unit,
) {
    val V = com.sharkaawy.carlauncher.shared.TripsView
    val s = remember(cur) { TripsCsv.summary(cur) }
    var more by remember { mutableStateOf(false) }
    val title = when {
        range == null -> stringResource(R.string.trips_p_all_title)
        period == V.WEEK && back == 0 -> stringResource(R.string.trips_last7)
        period == V.WEEK -> dayText(range.from, "d MMM") + " – " + dayText(range.to, "d MMM")
        period == V.MONTH -> monthTitle(com.sharkaawy.carlauncher.shared.Days.text(range.from).take(7))
        else -> com.sharkaawy.carlauncher.shared.Days.ymd(range.from).first.toString()
    }
    val HF = com.sharkaawy.carlauncher.shared.HomeFigures
    val days = remember(cur) { TripsCsv.byDay(cur) }
    val longest = days.filter { it.km > 0f }.maxByOrNull { it.km }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (range != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.trips_older)) }
                Text(title, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                if (range != null) IconButton(onNewer, enabled = back > 0) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.trips_newer)) }
            }
            // the distance with its change against the period before, then trips, driving time and days
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(fmt1(s.km).removeSuffix(".0"), fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp)
                        Text(stringResource(R.string.unit_km), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = muted, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    Text(
                        androidx.compose.ui.res.pluralStringResource(R.plurals.trips_n, s.trips, s.trips) + " · " +
                            stringResource(R.string.trips_drive_time, s.minutes / 60, s.minutes % 60) +
                            (if (days.isNotEmpty()) " · " + androidx.compose.ui.res.pluralStringResource(R.plurals.trips_days_n, days.size, days.size) else ""),
                        fontSize = 12.sp, color = muted, maxLines = 1,
                    )
                }
                if (range != null) HF.changePct(s.km, prev.sumOf { it.km.toDouble() }.toFloat())?.let { ch ->
                    // more distance is neither good nor bad: shown in a neutral tone
                    Text(
                        when { ch > 0 -> "▲ $ch%"; ch < 0 -> "▼ ${-ch}%"; else -> "= 0%" },
                        Modifier.padding(bottom = 4.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(PhoneColors.veil(0x1A)).padding(horizontal = 9.dp, vertical = 2.dp),
                        fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            TripBarsChart(bars)
            if (longest != null && days.size > 1) {
                val d = com.sharkaawy.carlauncher.shared.Days.of(longest.day)?.let { dayText(it, "d MMMM") } ?: longest.day
                Text(
                    stringResource(R.string.trips_longest_day, d, fmt1(longest.km).removeSuffix(".0")),
                    Modifier.padding(top = 8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(9.dp)).background(PhoneColors.veil(0x14)).padding(horizontal = 9.dp, vertical = 2.dp),
                    fontSize = 11.sp, color = muted, maxLines = 1,
                )
            }
            // the three figures in one strip, split by thin lines, each against the period before
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(Color(0x38090C1E))
                    .border(1.dp, PhoneColors.veil(0x14), androidx.compose.foundation.shape.RoundedCornerShape(16.dp)),
            ) {
                val cell = Modifier.weight(1f).padding(vertical = 9.dp)
                val line = @Composable { Box(Modifier.width(1.dp).fillMaxHeight().background(PhoneColors.veil(0x14))) }
                val c = TripsCsv.cost(s.liters, price)
                val prevL = prev.sumOf { (it.liters ?: 0f).toDouble() }.toFloat()
                if (c != null) StripFigure(String.format(java.util.Locale.US, "%.2f", c), curSign(currency).ifBlank { null }, stringResource(R.string.home_m_cost), HF.changePct(c, TripsCsv.cost(prevL, price) ?: 0f), false, cell)
                else StripFigure(fmt1(s.liters), stringResource(R.string.trips_unit_l), stringResource(R.string.home_m_liters), HF.changePct(s.liters, prevL), false, cell)
                line()
                val l = V.l100(cur)
                StripFigure(l?.let { fmt1(it) } ?: "—", stringResource(R.string.trips_unit_l100), stringResource(R.string.trips_consumption), l?.let { HF.changePct(it, V.l100(prev) ?: 0f) }, false, cell)
                line()
                val e = V.eco(cur); val pe = V.eco(prev)
                StripFigure(
                    e?.toString() ?: "—", "/100", stringResource(R.string.trips_stat_eco), null, true, cell, valueColor = e?.let { ecoColor(it) },
                    points = if (e != null && pe != null && pe > 0) e - pe else null,
                )
            }
            TextButton({ more = !more }, Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(if (more) R.string.trips_less else R.string.trips_more), fontSize = 12.5.sp)
                Icon(if (more) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
            }
            if (more) { SummaryCards(s, price, currency); Spacer(Modifier.height(8.dp)) }
        }
    }
}

/** One figure of the strip: the value with its unit, its name, and the change (or points) against the period before. */
@Composable
private fun StripFigure(value: String, unit: String?, label: String, change: Int?, higherIsBetter: Boolean, modifier: Modifier, valueColor: Color? = null, points: Int? = null) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = valueColor ?: Color.Unspecified, lineHeight = 22.sp)
            if (unit != null) Text(unit, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(bottom = 3.dp))
        }
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        val d = points ?: change
        if (d != null) {
            val good = if (d == 0) null else (d > 0) == higherIsBetter
            Text(
                when { d > 0 -> "▲ $d"; d < 0 -> "▼ ${-d}"; else -> "= 0" } + if (points == null) "%" else "",
                fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                color = when (good) { null -> MaterialTheme.colorScheme.onSurfaceVariant; true -> MaintGood; false -> MaintBad },
            )
        }
    }
}

/** A bar for each day (or month): today's in yellow, empty days left blank, a dashed line at the average of the days driven;
 *  laid out right to left in Arabic like the text. */
@Composable
private fun TripBarsChart(b: com.sharkaawy.carlauncher.shared.TripBars) {
    if (b.km.isEmpty()) return
    val max = (b.km.maxOrNull() ?: 0f).coerceAtLeast(1f)
    val driven = b.km.filter { it > 0f }
    val avg = if (driven.size > 1) driven.sum() / driven.size else null
    val bar = Orange1.copy(alpha = 0.75f); val now = PhoneColors.amber
    val base = PhoneColors.veil(0x1F); val avgLine = PhoneColors.veil(0x59)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth().height(84.dp)) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val n = b.km.size
                val gap = (if (n > 20) 3.dp else 6.dp).toPx()
                val w = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
                val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                val top = 14.dp.toPx() // room for the average label
                val h0 = size.height - top
                b.km.forEachIndexed { i, v ->
                    if (v <= 0f) return@forEachIndexed
                    val h = (v / max * h0).coerceAtLeast(4.dp.toPx())
                    val x = (if (rtl) n - 1 - i else i) * (w + gap)
                    drawRoundRect(
                        if (i == b.today) now else bar,
                        androidx.compose.ui.geometry.Offset(x, size.height - h), androidx.compose.ui.geometry.Size(w, h),
                        androidx.compose.ui.geometry.CornerRadius(minOf(w / 3, 4.dp.toPx())),
                    )
                }
                drawLine(base, androidx.compose.ui.geometry.Offset(0f, size.height - 0.5f), androidx.compose.ui.geometry.Offset(size.width, size.height - 0.5f), 1.dp.toPx())
                if (avg != null) {
                    val y = size.height - avg / max * h0
                    drawLine(avgLine, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx(),
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                }
            }
            if (avg != null) {
                // the label sits at the far end of the average line, just above it
                val frac = avg / max
                Text(
                    stringResource(R.string.trips_avg_km, fmt1(avg).removeSuffix(".0")),
                    Modifier.align(Alignment.BottomEnd).padding(bottom = (70.dp * frac) + 2.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).background(Color(0xCC33305E)).padding(horizontal = 5.dp),
                    fontSize = 9.5.sp, lineHeight = 13.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, b.labels.size / 2, b.labels.size - 1).distinct().forEach { Text(b.labels[it], fontSize = 10.sp, color = muted) }
        }
    }
}

/** The findings in plain words, each with a small icon; the best trip opens with a tap. */
@Composable
private fun TripInsights(list: List<com.sharkaawy.carlauncher.shared.TripInsight>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.trips_insights))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                list.forEachIndexed { i, ins ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    val (icon, tone, text) = when (ins) {
                        is com.sharkaawy.carlauncher.shared.TripInsight.FuelChange ->
                            if (ins.pct > 0) Triple(Icons.AutoMirrored.Rounded.TrendingUp, MaintBad, stringResource(R.string.ins_fuel_up, ins.pct))
                            else Triple(Icons.AutoMirrored.Rounded.TrendingDown, MaintGood, stringResource(R.string.ins_fuel_down, -ins.pct))
                        is com.sharkaawy.carlauncher.shared.TripInsight.RushHour -> Triple(Icons.Rounded.Schedule, MaintWarn, stringResource(R.string.ins_rush, fmt1(ins.l100), ins.pctAbove))
                        is com.sharkaawy.carlauncher.shared.TripInsight.ShortTrips -> Triple(
                            Icons.Rounded.Traffic, MaintBad,
                            if (ins.l100 != null) stringResource(R.string.ins_short_l, ins.sharePct, fmt1(ins.l100)) else stringResource(R.string.ins_short, ins.sharePct),
                        )
                        is com.sharkaawy.carlauncher.shared.TripInsight.BestTrip -> Triple(
                            Icons.Rounded.Star, Orange1,
                            stringResource(R.string.ins_best, (com.sharkaawy.carlauncher.shared.Days.of(ins.trip.day)?.let { dayText(it, "EEEE d MMMM") } ?: ins.trip.day) + " " + ins.trip.start.drop(11).take(5), ins.trip.ecoScore ?: 0),
                        )
                        is com.sharkaawy.carlauncher.shared.TripInsight.BusiestDay -> Triple(
                            Icons.Rounded.Today, Color(0xFF82B1FF),
                            stringResource(R.string.ins_busy, dayText(com.sharkaawy.carlauncher.shared.Days.of(2026, 12, 13 + ins.weekday), "EEEE"), ins.sharePct),
                        )
                    }
                    val click = (ins as? com.sharkaawy.carlauncher.shared.TripInsight.BestTrip)?.let { b -> { Hub.openTripRoute(b.trip) } }
                    Row(
                        Modifier.fillMaxWidth().then(if (click != null) Modifier.clickable(onClick = click) else Modifier).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(34.dp).background(tone.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(20.dp), tint = tone)
                        }
                        Text(text, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }
        }
    }
}

/** One day: its name (today, yesterday or the date), its totals, its trips, and the short ones folded under one line. */
@Composable
private fun TripDay(d: com.sharkaawy.carlauncher.shared.DayTotals, minKm: Float, today: Long, price: Float?, currency: String) {
    val visible = d.trips.filter { it.km >= minKm }
    val tiny = d.trips.filter { it.km < minKm }
    var showTiny by remember { mutableStateOf(false) }
    val e = com.sharkaawy.carlauncher.shared.Days.of(d.day)
    val sameYear = e != null && com.sharkaawy.carlauncher.shared.Days.ymd(e).first == com.sharkaawy.carlauncher.shared.Days.ymd(today).first
    val name = if (e == null) d.day else dayText(e, if (sameYear) "EEEE d MMMM" else "EEEE d MMMM yyyy")
    val title = when (e) { today -> stringResource(R.string.trips_today, name); today - 1 -> stringResource(R.string.trips_yesterday, name); else -> name }
    val km = visible.sumOf { it.km.toDouble() }.toFloat()
    val liters = visible.sumOf { (it.liters ?: 0f).toDouble() }.toFloat()
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Orange1)
            Text(
                androidx.compose.ui.res.pluralStringResource(R.plurals.trips_n, visible.size, visible.size) + "  ·  " + stringResource(R.string.trips_row_km, fmt1(km)) + costSuffix(TripsCsv.cost(liters, price), currency),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        visible.forEach { t -> TripCard(t, price, currency) }
        if (tiny.isNotEmpty()) {
            Text(
                if (showTiny) stringResource(R.string.trips_tiny_hide) else stringResource(R.string.trips_tiny_shown, tiny.size, fmt1(tiny.sumOf { it.km.toDouble() }.toFloat())) + " ▾",
                Modifier.fillMaxWidth().clickable { showTiny = !showTiny }.padding(vertical = 4.dp), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (showTiny) tiny.forEach { t -> TripCard(t, price, currency) }
        }
    }
}

/** A trip: a stripe in the colour of its driving score, the times, minutes and speeds, then the distance and the cost; a tap opens its route. */
@Composable
private fun TripCard(t: com.sharkaawy.carlauncher.shared.PhoneTrip, price: Float?, currency: String) {
    val tone = t.ecoScore?.let { ecoColor(it) } ?: PhoneColors.veil(0x33)
    Card(Modifier.fillMaxWidth().clickable { Hub.openTripRoute(t) }) {
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(tone))
            Row(Modifier.weight(1f).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(t.times, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.trips_row_detail, t.minutes, t.avgKmh, t.maxKmh), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    t.ecoScore?.let { e ->
                        Box(Modifier.padding(top = 2.dp).background(tone.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                            Text(stringResource(R.string.trips_eco_chip, e), fontSize = 11.sp, color = tone)
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.trips_row_km, fmt1(t.km)), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    TripsCsv.cost(t.liters, price)?.let { Text("≈ " + fmt1(it) + (if (currency.isBlank()) "" else " " + curSign(currency)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/** "2026-11" as "November 2026" (in the language of the phone). */
private fun monthTitle(ym: String): String {
    val y = ym.take(4); val m = ym.drop(5).take(2).toIntOrNull() ?: return ym
    val names = java.text.DateFormatSymbols(java.util.Locale.getDefault()).months
    return (names.getOrNull(m - 1)?.takeIf { it.isNotBlank() } ?: ym.drop(5)) + " " + y
}

private fun fmt1(v: Float) = String.format(java.util.Locale.US, "%.1f", v)

internal fun maintName(id: String): Int = when (id) {
    "oil" -> R.string.maint_oil; "tires" -> R.string.maint_tires; "air_filter" -> R.string.maint_air_filter; "cabin_filter" -> R.string.maint_cabin_filter
    "brakes" -> R.string.maint_brakes; "brake_fluid" -> R.string.maint_brake_fluid; "coolant" -> R.string.maint_coolant; else -> R.string.maint_inspection
}

/**
 * The service list, most urgent first: a summary (odometer, km a day, how many items stand where), then overdue, coming up, in good
 * shape and not set yet. The "due around" date comes from how much the car is driven; an overdue item can be snoozed a week.
 */
@Composable
private fun MaintTab() {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val data by Hub.maint.collectAsStateWithLifecycle()
    val trips by Hub.trips.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<com.sharkaawy.carlauncher.shared.MaintRow?>(null) }
    var doing by remember { mutableStateOf<com.sharkaawy.carlauncher.shared.MaintRow?>(null) }
    val sync by Hub.maintSync.collectAsStateWithLifecycle()
    // Opening the page asks the unit for its latest list, and again every 30 seconds while it stays open.
    LaunchedEffect(unit?.host) { while (unit != null) { Hub.syncMaintenance(); kotlinx.coroutines.delay(30_000) } }
    val now = System.currentTimeMillis()
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
    val kmDay = remember(trips, today) { com.sharkaawy.carlauncher.shared.MaintPlan.kmPerDay(trips?.trips.orEmpty(), today) }
    val groups = com.sharkaawy.carlauncher.shared.MaintPlan.groups(data.rows, data.odo, now, kmDay)
    editing?.let { MaintEditDialog(it, data.odo) { editing = null } }
    doing?.let { MaintDoneDialog(it, data.odo) { doing = null } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.tab_maint), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item { MaintSummary(data.odo, kmDay, groups) }
        if (unit == null) item { Text(stringResource(R.string.files_not_paired), color = MaintWarn, fontSize = 14.sp) }
        else item { MaintSyncLine(sync) }
        groups.filter { it.rows.isNotEmpty() }.forEach { g ->
            item(key = "h_" + g.state) { MaintHeader(g.state, g.rows.size) }
            when (g.state) {
                com.sharkaawy.carlauncher.shared.MaintState.OVERDUE, com.sharkaawy.carlauncher.shared.MaintState.SOON ->
                    items(g.rows, key = { it.first.id }) { (r, st) ->
                        MaintUrgentCard(r, st, data.odo, now, kmDay, onDone = { doing = r }, onEdit = { editing = r })
                    }
                com.sharkaawy.carlauncher.shared.MaintState.OK -> item(key = "ok") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            g.rows.forEachIndexed { i, (r, st) ->
                                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                MaintOkRow(r, st, data.odo, now, kmDay, onDone = { doing = r }, onEdit = { editing = r })
                            }
                        }
                    }
                }
                else -> item(key = "unset") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.maint_unset_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            g.rows.forEach { (r, _) ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(maintName(r.id)), Modifier.weight(1f), fontSize = 15.sp)
                                    TextButton({ editing = r }) { Text(stringResource(R.string.maint_set)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Text(stringResource(R.string.maint_sync_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

/** When the list last reached the screen, or why the latest try did not, with a button to try again now. */
@Composable
private fun MaintSyncLine(sync: Hub.MaintSyncState) {
    val ago = sync.atMs.takeIf { it > 0 }?.let { ((System.currentTimeMillis() - it) / 60_000).coerceAtLeast(0) }
    val text = when {
        sync.error == "pin" -> stringResource(R.string.maint_sync_pin)
        sync.error == "old" -> stringResource(R.string.maint_sync_old)
        sync.error != null -> stringResource(R.string.maint_sync_fail)
        ago == null -> stringResource(R.string.maint_sync_never)
        ago == 0L -> stringResource(R.string.maint_sync_now)
        else -> stringResource(R.string.maint_sync_ago, ago.toInt())
    }
    val color = if (sync.error != null) MaintWarn else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (sync.error != null) Icons.Rounded.SyncProblem else Icons.Rounded.Sync, null, Modifier.size(18.dp), tint = color)
        Spacer(Modifier.width(6.dp))
        Text(text, Modifier.weight(1f), fontSize = 13.sp, color = color)
        TextButton({ Hub.syncMaintenance() }) { Text(stringResource(R.string.maint_sync_try)) }
    }
}

private val MaintBad: Color get() = PhoneColors.red
private val MaintWarn: Color get() = PhoneColors.amber
private val MaintGood: Color get() = PhoneColors.green

private fun maintColor(s: com.sharkaawy.carlauncher.shared.MaintState) = when (s) {
    com.sharkaawy.carlauncher.shared.MaintState.OVERDUE -> MaintBad
    com.sharkaawy.carlauncher.shared.MaintState.SOON -> MaintWarn
    com.sharkaawy.carlauncher.shared.MaintState.OK -> MaintGood
    else -> Color(0xFF9E9E9E)
}

private fun maintSection(s: com.sharkaawy.carlauncher.shared.MaintState) = when (s) {
    com.sharkaawy.carlauncher.shared.MaintState.OVERDUE -> R.string.maint_sec_overdue
    com.sharkaawy.carlauncher.shared.MaintState.SOON -> R.string.maint_sec_soon
    com.sharkaawy.carlauncher.shared.MaintState.OK -> R.string.maint_sec_ok
    else -> R.string.maint_sec_unset
}

/** The odometer, km a day, and a count per state. */
@Composable
private fun MaintSummary(odo: Double, kmDay: Double?, groups: List<com.sharkaawy.carlauncher.shared.MaintPlan.Group>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.maint_summary_odo), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (odo > 0) stringResource(R.string.maint_km_fmt, odo.roundToInt()) else "—", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.maint_summary_avg), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(kmDay?.let { stringResource(R.string.maint_avg_fmt, it.roundToInt()) } ?: "—", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (odo <= 0) Text(stringResource(R.string.maint_odo_unknown), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.forEach { g ->
                    val c = maintColor(g.state)
                    Column(
                        Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.14f)).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(g.rows.size.toString(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c)
                        Text(stringResource(maintSection(g.state)), fontSize = 11.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun MaintHeader(s: com.sharkaawy.carlauncher.shared.MaintState, count: Int) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(maintColor(s)))
        Text(stringResource(maintSection(s)) + "  ($count)", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** "1,200 km · 15 days" (without signs: the words around it say whether it is left or overdue). */
@Composable
private fun maintParts(st: com.sharkaawy.carlauncher.shared.MaintStanding) = listOfNotNull(
    st.kmLeft?.let { stringResource(R.string.maint_km_fmt, kotlin.math.abs(it)) },
    st.daysLeft?.let { stringResource(R.string.maint_days_fmt, kotlin.math.abs(it)) },
).joinToString(" · ")

private fun maintDay(ms: Long): String = java.text.SimpleDateFormat("d MMMM", java.util.Locale.getDefault()).format(java.util.Date(ms))

/** An overdue or coming-up item: how far past or how much is left, the likely date, the bar, and its actions. */
@Composable
private fun MaintUrgentCard(
    r: com.sharkaawy.carlauncher.shared.MaintRow, st: com.sharkaawy.carlauncher.shared.MaintStanding, odo: Double, now: Long, kmDay: Double?,
    onDone: () -> Unit, onEdit: () -> Unit,
) {
    val overdue = st.state == com.sharkaawy.carlauncher.shared.MaintState.OVERDUE
    val c = maintColor(st.state)
    Card(Modifier.fillMaxWidth(), tint = if (overdue) MaintBad.copy(alpha = 0.5f) else null) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(maintName(r.id)), Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                IconButton(onEdit) { Icon(Icons.Rounded.Tune, stringResource(R.string.maint_edit), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val parts = maintParts(st)
                val realOverdue = (st.kmLeft ?: 1) <= 0 || (st.daysLeft ?: 1) <= 0
                Text(stringResource(if (realOverdue) R.string.maint_overdue else R.string.maint_left, parts), fontSize = 14.sp, color = c)
                if (realOverdue && r.snoozedUntilMs > now) {
                    Text(stringResource(R.string.maint_snoozed, maintDay(r.snoozedUntilMs)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (!realOverdue) {
                    com.sharkaawy.carlauncher.shared.MaintPlan.etaDays(st, kmDay)?.let { d ->
                        Text(stringResource(R.string.maint_eta, maintDay(now + d * 86_400_000L)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val p = com.sharkaawy.carlauncher.shared.MaintPlan.progress(r, odo, now) ?: 0f
                LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().height(6.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(3.dp)), color = c, trackColor = c.copy(alpha = 0.18f))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onDone, Modifier.weight(1f)) { Text(stringResource(R.string.maint_done_now), maxLines = 1) }
                    if (overdue) OutlinedButton({ Hub.maintSnooze(r.id) }, Modifier.weight(1f)) { Text(stringResource(R.string.maint_snooze), maxLines = 1) }
                }
            }
        }
    }
}

/** An item in good shape: one compact line with a thin bar; the tick records it done, a tap edits it. */
@Composable
private fun MaintOkRow(
    r: com.sharkaawy.carlauncher.shared.MaintRow, st: com.sharkaawy.carlauncher.shared.MaintStanding, odo: Double, now: Long, kmDay: Double?,
    onDone: () -> Unit, onEdit: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(maintName(r.id)), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val eta = com.sharkaawy.carlauncher.shared.MaintPlan.etaDays(st, kmDay)
            Text(
                stringResource(R.string.maint_left, maintParts(st)) + (eta?.let { " · " + stringResource(R.string.maint_eta, maintDay(now + it * 86_400_000L)) } ?: ""),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
            )
            val p = com.sharkaawy.carlauncher.shared.MaintPlan.progress(r, odo, now) ?: 0f
            LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth(0.7f).height(3.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp)), color = MaintGood, trackColor = MaintGood.copy(alpha = 0.18f))
        }
        IconButton(onDone) { Icon(Icons.Rounded.CheckCircle, stringResource(R.string.maint_done_now), tint = MaintGood) }
    }
}

/** "Done": the reading and the day it was done (today unless changed), and, when the car log is open to this phone, what it cost. */
@Composable
private fun MaintDoneDialog(row: com.sharkaawy.carlauncher.shared.MaintRow, odo: Double, onClose: () -> Unit) {
    val licensed by Hub.licensed.collectAsStateWithLifecycle()
    var reading by remember { mutableStateOf(if (odo > 0) odo.roundToInt().toString() else "") }
    var day by remember { mutableStateOf<Long?>(System.currentTimeMillis()) }
    var cost by remember { mutableStateOf("") }
    val name = stringResource(maintName(row.id))
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    reading, { reading = it.filter(Char::isDigit).take(7) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.maint_done_odo)) }, suffix = { Text(stringResource(R.string.unit_km)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                DateField(stringResource(R.string.maint_done_date), day, false) { day = it ?: day }
                if (licensed) {
                    OutlinedTextField(
                        cost, { v -> cost = v.filter { it.isDigit() || it == '.' }.take(9) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.maint_done_cost)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Text(stringResource(R.string.maint_done_cost_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton({
                Hub.maintDoneAt(row.id, reading.toDoubleOrNull() ?: odo, day ?: System.currentTimeMillis(), cost.toDoubleOrNull(), name)
                onClose()
            }) { Text(stringResource(R.string.site_save)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.lic_cancel)) } },
    )
}

/** The interval of one service (every N km, every N months) and, optionally, when it was last done (how many km and months ago). */
@Composable
private fun MaintEditDialog(row: com.sharkaawy.carlauncher.shared.MaintRow, odo: Double, onClose: () -> Unit) {
    var km by remember { mutableStateOf(row.km?.toString() ?: "") }
    var months by remember { mutableStateOf(row.months?.toString() ?: "") }
    var kmAgo by remember { mutableStateOf("") }
    var monthsAgo by remember { mutableStateOf("") }
    val digits = KeyboardOptions(keyboardType = KeyboardType.Number)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(maintName(row.id))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(km, { km = it.filter(Char::isDigit).take(7) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.maint_every_km)) }, suffix = { Text(stringResource(R.string.unit_km)) }, keyboardOptions = digits)
                OutlinedTextField(months, { months = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.maint_every_months)) }, keyboardOptions = digits)
                OutlinedTextField(kmAgo, { kmAgo = it.filter(Char::isDigit).take(7) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.maint_last_km_ago)) }, keyboardOptions = digits)
                OutlinedTextField(monthsAgo, { monthsAgo = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.maint_last_months_ago)) }, keyboardOptions = digits)
            }
        },
        confirmButton = {
            TextButton({
                Hub.maintChange(row.id) { r ->
                    val ago = kmAgo.toIntOrNull(); val mAgo = monthsAgo.toIntOrNull()
                    var n = r.copy(km = km.toIntOrNull()?.takeIf { it > 0 }, months = months.toIntOrNull()?.takeIf { it > 0 })
                    if (ago != null || mAgo != null) {
                        n = n.copy(
                            lastKm = ago?.let { (odo - it).coerceAtLeast(0.0) } ?: n.lastKm,
                            lastMs = mAgo?.let { System.currentTimeMillis() - (it * 30.44 * 86_400_000L).toLong() } ?: n.lastMs,
                        )
                    }
                    n
                }
                onClose()
            }) { Text(stringResource(R.string.site_save)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.lic_cancel)) } },
    )
}

/** The trips settings: what a litre costs, in which currency, and whether short trips are hidden. Everything typed here is kept on the phone. */
@Composable
private fun TripsSettingsDialog(onOpenFile: () -> Unit, onClose: () -> Unit) {
    var minText by remember { mutableStateOf(Hub.minKmText()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.trips_settings_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    minText, { minText = it; Hub.setMinKm(it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.trips_hide_below_label)) }, suffix = { Text(stringResource(R.string.unit_km)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(stringResource(R.string.trips_hide_below_help), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.trips_settings_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton({ onOpenFile(); onClose() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.trips_open_file)) }
                Text(stringResource(R.string.trips_open_file_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.trips_settings_done)) } },
    )
}

/** "  ·  ≈ 12.5 EGP", or nothing when the cost is not known. */
@Composable
private fun costSuffix(cost: Float?, currency: String) = if (cost == null) "" else "  ·  ≈ " + fmt1(cost) + (if (currency.isBlank()) "" else " " + curSign(currency))

/** A currency as people read it: in Arabic the Gulf and Egyptian codes become their short Arabic signs ("omr" → "ر.ع"); other codes in capitals. */
@Composable
internal fun curSign(c: String): String = curSignOf(c, androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl)

/** [curSign] outside composition: [rtl] picks the Arabic short signs. */
internal fun curSignOf(c: String, rtl: Boolean): String {
    val t = c.trim()
    if (rtl) {
        when (t.lowercase()) {
            "omr" -> return "ر.ع"; "sar" -> return "ر.س"; "aed" -> return "د.إ"; "kwd" -> return "د.ك"
            "qar" -> return "ر.ق"; "bhd" -> return "د.ب"; "egp" -> return "ج.م"; "jod" -> return "د.أ"
        }
    }
    return if (t.length in 2..4 && t.all { it in 'a'..'z' || it in 'A'..'Z' }) t.uppercase() else t
}

/** The fuel price (typed once, kept on the phone) that the costs are worked out with. */
@Composable
private fun PriceCard() {
    val currency by Hub.currency.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf(Hub.fuelPriceText()) }
    val price by Hub.fuelPrice.collectAsStateWithLifecycle()
    // A price that came from the unit replaces what the box shows (what is being typed already matches it).
    LaunchedEffect(price) { if (text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it > 0f } != price) text = Hub.fuelPriceText() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            text, { text = it; Hub.setFuelPrice(it) }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.trips_price_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        OutlinedTextField(currency, { Hub.setCurrency(it) }, Modifier.weight(0.6f), singleLine = true, label = { Text(stringResource(R.string.trips_currency_label)) })
    }
}

private fun ecoColor(score: Int): Color = when { score >= 80 -> PhoneColors.green; score >= 60 -> PhoneColors.amber; else -> PhoneColors.red }

@Composable
private fun SummaryCards(s: com.sharkaawy.carlauncher.shared.TripsSummary, price: Float?, currency: String) {
    @Composable
    fun Stat(label: Int, value: String, modifier: Modifier) {
        Card(modifier) {
            Column(Modifier.padding(12.dp)) {
                Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(stringResource(label), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(R.string.trips_stat_trips, s.trips.toString(), Modifier.weight(1f))
            Stat(R.string.trips_stat_km, fmt1(s.km), Modifier.weight(1f))
            Stat(R.string.trips_stat_hours, fmt1(s.minutes / 60f), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(R.string.trips_stat_liters, fmt1(s.liters), Modifier.weight(1f))
            Stat(R.string.trips_stat_l100, s.lPer100?.let { fmt1(it) } ?: "—", Modifier.weight(1f))
            Stat(R.string.trips_stat_top, s.maxKmh.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val cost = TripsCsv.cost(s.liters, price)
            Stat(R.string.trips_stat_cost, if (cost == null) "—" else fmt1(cost) + (if (currency.isBlank()) "" else " " + curSign(currency)), Modifier.weight(1f))
            Stat(R.string.trips_stat_eco, s.avgEco?.toString() ?: "—", Modifier.weight(1f))
            // The average speed over all the trips: the distance over the time driven.
            Stat(R.string.trips_stat_avg, if (s.minutes <= 0 || s.km <= 0f) "—" else fmt1(s.km / (s.minutes / 60f)), Modifier.weight(1f))
        }
        // What the car log says was really bought, beside the trips' estimate above.
        val log by GarageStore.data.collectAsStateWithLifecycle()
        val fills = log.entries.filter { it.cat == "fuel" }
        if (fills.isNotEmpty()) {
            val liters = fills.sumOf { it.liters ?: 0.0 }
            val paid = fills.sumOf { it.amount }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        com.sharkaawy.carlauncher.shared.Garage.money(liters) + " L  •  " + com.sharkaawy.carlauncher.shared.Garage.money(paid) + (if (currency.isBlank()) "" else " " + curSign(currency)),
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    )
                    Text(stringResource(R.string.trips_actual_fuel, fills.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun TripRow(t: com.sharkaawy.carlauncher.shared.PhoneTrip, price: Float?, currency: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.times, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.trips_row_detail, t.minutes, t.avgKmh, t.maxKmh) + (t.maxCoolantC?.let { "  ·  $it°C" } ?: ""),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                t.ecoScore?.let { e ->
                    Text(
                        stringResource(R.string.trips_eco_detail, e, t.hardBrakes ?: 0, t.hardAccels ?: 0),
                        fontSize = 12.sp, color = ecoColor(e),
                    )
                }
            }
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                Text(stringResource(R.string.trips_row_km, fmt1(t.km)), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                t.lPer100?.let { Text(stringResource(R.string.trips_row_l100, fmt1(it)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                TripsCsv.cost(t.liters, price)?.let { Text("≈ " + fmt1(it) + (if (currency.isBlank()) "" else " " + curSign(currency)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** One line of the travel check: green (fine), yellow (look at it), red (before leaving), grey (not known). */
private data class CheckLine(val tone: Color, val title: String, val sub: String, val tab: Int? = null)

private val CheckGrey = Color(0xFF9E9E9E)

/**
 * "Ready for the road": what the app already knows (service, fuel, trouble codes, papers) and a few checks ticked by hand,
 * kept for three days. The break reminder and the prayer times are set on the screen.
 */
@Composable
private fun TravelCheckTab(onTab: (Int) -> Unit) {
    // The hand-ticked checks are changed on a page of their own, which comes back here for the review.
    var editingChecks by remember { mutableStateOf(false) }
    if (editingChecks) { TravelChecklistEditor { editingChecks = false }; return }
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val maint by Hub.maint.collectAsStateWithLifecycle()
    val now by Hub.carNow.collectAsStateWithLifecycle()
    val log by GarageStore.data.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("travel_check", android.content.Context.MODE_PRIVATE) }
    val nowMs = System.currentTimeMillis()
    val manual = remember { TravelChecklist.load(ctx) }
    val manualIds = manual.map { it.id }
    var ticks by remember { mutableStateOf(manualIds.associateWith { sp.getLong(it, 0L) }) }
    LaunchedEffect(unit?.host) { if (unit != null) { Hub.syncCarSettings(); Hub.syncMaintenance() } }

    val lines = ArrayList<CheckLine>()
    // Service: each overdue item in red, the coming ones in yellow.
    val groups = com.sharkaawy.carlauncher.shared.MaintPlan.groups(maint.rows, maint.odo, nowMs, null)
    val overdue = groups.firstOrNull { it.state == com.sharkaawy.carlauncher.shared.MaintState.OVERDUE }?.rows.orEmpty()
    val soon = groups.firstOrNull { it.state == com.sharkaawy.carlauncher.shared.MaintState.SOON }?.rows.orEmpty()
    overdue.forEach { (r, st) -> lines += CheckLine(MaintBad, stringResource(maintName(r.id)), stringResource(R.string.maint_overdue, maintParts(st)) + " · " + stringResource(R.string.tc_before_trip), 13) }
    soon.forEach { (r, st) -> lines += CheckLine(MaintWarn, stringResource(maintName(r.id)), stringResource(R.string.maint_left, maintParts(st)), 13) }
    if (overdue.isEmpty() && soon.isEmpty()) lines += if (maint.rows.none { it.lastKm != null || it.lastMs != null }) CheckLine(CheckGrey, stringResource(R.string.tc_maint), stringResource(R.string.tc_maint_unset), 13)
        else CheckLine(MaintGood, stringResource(R.string.tc_maint), stringResource(R.string.tc_maint_ok), 13)
    // Fuel, as the screen last said.
    val n = now
    val fuel = n?.fuelPct
    lines += when {
        fuel == null -> CheckLine(CheckGrey, stringResource(R.string.home_fuel), stringResource(R.string.home_now_unknown))
        else -> {
            val range = n.rangeKm?.let { stringResource(R.string.tc_fuel_range, it) } ?: ""
            when {
                fuel < 35f -> CheckLine(MaintBad, stringResource(R.string.tc_fuel, fuel.roundToInt()), range + stringResource(R.string.tc_fuel_fill), 14)
                fuel < 60f -> CheckLine(MaintWarn, stringResource(R.string.tc_fuel, fuel.roundToInt()), range + stringResource(R.string.tc_fuel_fill_city), 14)
                else -> CheckLine(MaintGood, stringResource(R.string.tc_fuel, fuel.roundToInt()), range.removeSuffix(" · "))
            }
        }
    }
    // Trouble codes from the screen's last OBD scan.
    lines += when {
        n == null || n.faults < 0 -> CheckLine(CheckGrey, stringResource(R.string.tc_faults), stringResource(R.string.tc_faults_none_scan))
        n.faults > 0 -> CheckLine(MaintBad, stringResource(R.string.tc_faults_n, n.faults), stringResource(R.string.tc_faults_check))
        else -> CheckLine(MaintGood, stringResource(R.string.tc_faults_ok), stringResource(R.string.tc_faults_at, android.text.format.DateUtils.getRelativeTimeSpanString(n.scanAt, nowMs, android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()))
    }
    // The papers in the car log.
    val papers = log.docs.filter { it.kind == "insurance" || it.kind == "registration" || it.kind == "license" }
    if (papers.isEmpty()) lines += CheckLine(CheckGrey, stringResource(R.string.tc_papers), stringResource(R.string.tc_papers_none), 14)
    else {
        val worst = papers.minByOrNull { com.sharkaawy.carlauncher.shared.Garage.daysLeft(it.expiry, nowMs) }!!
        val days = com.sharkaawy.carlauncher.shared.Garage.daysLeft(worst.expiry, nowMs)
        lines += when {
            days < 0 -> CheckLine(MaintBad, docLabel(ctx, worst.kind, worst.title), stringResource(R.string.tc_paper_expired), 14)
            days <= 30 -> CheckLine(MaintWarn, docLabel(ctx, worst.kind, worst.title), stringResource(R.string.tc_paper_soon, days), 14)
            else -> CheckLine(MaintGood, stringResource(R.string.tc_papers_ok), papers.joinToString(" · ") { docLabel(ctx, it.kind, it.title) }, 14)
        }
    }
    val fresh = manualIds.count { nowMs - (ticks[it] ?: 0L) < 3 * 86_400_000L }
    val good = lines.count { it.tone == MaintGood } + fresh
    val total = lines.size + manualIds.size
    val attention = lines.count { it.tone == MaintBad || it.tone == MaintWarn }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val ringTone = if (attention == 0 && good == total) MaintGood else if (lines.any { it.tone == MaintBad }) MaintBad else MaintWarn
                    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val w = 8.dp.toPx()
                            val tl = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                            val sz = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                            drawArc(PhoneColors.veil(0x22), 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                            drawArc(ringTone, -90f, 360f * good / total.coerceAtLeast(1), false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        }
                        Text("$good/$total", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (good == total) R.string.tc_ready else if (lines.any { it.tone == MaintBad }) R.string.tc_not_ready else R.string.tc_almost), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(if (attention > 0) stringResource(R.string.tc_attention, attention) else stringResource(R.string.tc_sub), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (unit == null) item { Text(stringResource(R.string.files_not_paired), color = MaintWarn, fontSize = 14.sp) }
        item {
            Card(Modifier.fillMaxWidth().clickable { onTab(20) }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Public, null, tint = Orange1)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.tab_roadtrip), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.rt_tile_sub), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { SectionTitle(stringResource(R.string.tc_auto)) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    lines.forEachIndexed { i, l ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            Modifier.fillMaxWidth().then(if (l.tab != null) Modifier.clickable { onTab(l.tab) } else Modifier).padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.size(28.dp).background(l.tone.copy(alpha = 0.18f), androidx.compose.foundation.shape.RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                                Text(if (l.tone == MaintGood) "✓" else if (l.tone == CheckGrey) "?" else "!", color = l.tone, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(l.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(l.sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.tc_manual), Modifier.weight(1f))
                TextButton({ editingChecks = true }) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.tc_edit))
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    if (manual.isEmpty()) Text(stringResource(R.string.tc_manual_empty), Modifier.padding(12.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    manual.forEach { ck -> val id = ck.id
                        val on = nowMs - (ticks[id] ?: 0L) < 3 * 86_400_000L
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                val v = if (on) 0L else System.currentTimeMillis()
                                sp.edit().putLong(id, v).apply(); ticks = ticks + (id to v)
                            }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(on, null)
                            Text(checkName(ck), fontSize = 15.sp)
                        }
                    }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.tp_title)) }
        item { TripPlanCard(n) }
        item { Text(stringResource(R.string.tc_screen_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

/**
 * Planning a long drive: the distance (there, or there and back) and the speed expected give the fuel, its cost, the fill-ups on
 * the way from the tank as the screen last said, and the time with a rest every two hours, from the car's own highway use.
 */
@Composable
private fun TripPlanCard(now: Hub.CarNow?) {
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("trip_plan", android.content.Context.MODE_PRIVATE) }
    var kmText by remember { mutableStateOf(sp.getString("km", "").orEmpty()) }
    var speed by remember { androidx.compose.runtime.mutableIntStateOf(sp.getInt("kmh", 100)) }
    var both by remember { mutableStateOf(sp.getBoolean("both", false)) }
    val trips by Hub.trips.collectAsStateWithLifecycle()
    val price by Hub.fuelPrice.collectAsStateWithLifecycle()
    val currency by Hub.currency.collectAsStateWithLifecycle()
    val car by Hub.carSet.collectAsStateWithLifecycle()
    val today = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
    val l100 = remember(trips) { trips?.trips?.let { com.sharkaawy.carlauncher.shared.TripPlan.highwayL100(it, today) } }
    TripPlanContent(
        kmText, { kmText = it.take(6); sp.edit().putString("km", kmText).apply() },
        both, { both = !both; sp.edit().putBoolean("both", both).apply() },
        speed, { speed = it; sp.edit().putInt("kmh", it).apply() },
        l100, now?.rangeKm, car.tank, price?.toDouble(), currency, System.currentTimeMillis(),
    )
}

/** The planner itself, from plain values (also drawn on its own for the screenshots). */
@Composable
internal fun TripPlanContent(
    kmText: String, onKm: (String) -> Unit, both: Boolean, onBoth: () -> Unit, speed: Int, onSpeed: (Int) -> Unit,
    l100: Double?, rangeKm: Int?, tank: Int?, price: Double?, currency: String, nowMs: Long,
) {
    val km = kmText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.0..5000.0 }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(kmText, onKm, Modifier.weight(1f), singleLine = true,
                    label = { Text(stringResource(R.string.tp_km)) }, suffix = { Text(stringResource(R.string.tp_km_unit)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                androidx.compose.material3.FilterChip(both, onBoth, label = { Text(stringResource(R.string.tp_both)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tp_speed), Modifier.weight(1f), fontSize = 14.sp)
                for (v in listOf(80, 100, 120)) androidx.compose.material3.FilterChip(speed == v, { onSpeed(v) },
                    label = { Text("$v") }, modifier = Modifier.padding(start = 6.dp))
            }
            if (km == null) Text(stringResource(R.string.tp_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else if (l100 == null) Text(stringResource(R.string.tp_no_use), fontSize = 13.sp, color = PhoneColors.amber)
            else {
                val p = com.sharkaawy.carlauncher.shared.TripPlan.plan(km, both, l100, rangeKm, tank, speed, price)
                fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
                fun hm(m: Int) = String.format(java.util.Locale.US, "%d:%02d", m / 60, m % 60)
                val arrive = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(nowMs + p.totalMin * 60_000L))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlanFigure(stringResource(R.string.tp_fuel), f1(p.liters) + " " + stringResource(R.string.tp_l), Modifier.weight(1f))
                    PlanFigure(stringResource(R.string.tp_cost), p.cost?.let { String.format(java.util.Locale.US, "%.2f", it) + " " + curSign(currency.ifBlank { stringResource(R.string.garage_cur_default) }) } ?: "--", Modifier.weight(1f))
                    PlanFigure(stringResource(R.string.tp_time), hm(p.totalMin), Modifier.weight(1f))
                }
                val fuelLine = when {
                    p.enoughNow == null -> stringResource(R.string.tp_fuel_unknown)
                    p.enoughNow -> stringResource(R.string.tp_fuel_enough)
                    p.fillFirst && p.stops == 0 -> stringResource(R.string.tp_fill_first)
                    p.fillFirst -> stringResource(R.string.tp_fill_first_and, p.stops)
                    else -> stringResource(R.string.tp_stops, p.stops)
                }
                Text(fuelLine, fontSize = 14.sp, color = if (p.enoughNow == true) PhoneColors.green else PhoneColors.amber)
                Text(stringResource(R.string.tp_detail, String.format(java.util.Locale.US, "%,.0f", p.km), f1(l100), p.rests, arrive), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PlanFigure(label: String, value: String, modifier: Modifier) {
    Column(modifier.background(PhoneColors.veil(0x14), androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(10.dp)) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** On the home page after a long journey (three days at most): its distance, time and breaks; a tap opens the summary. */
@Composable
private fun HomeJourney() {
    val trips by Hub.trips.collectAsStateWithLifecycle()
    val j = remember(trips) { com.sharkaawy.carlauncher.shared.Journeys.latest(trips?.trips.orEmpty()) } ?: return
    val endMin = com.sharkaawy.carlauncher.shared.Journeys.minutes(j.end) ?: return
    val nowMin = com.sharkaawy.carlauncher.shared.Journeys.minutes(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())) ?: return
    if (nowMin - endMin > 3 * 1440) return
    var open by remember { mutableStateOf(false) }
    if (open) JourneyDialog(j) { open = false }
    Card(Modifier.fillMaxWidth().clickable { open = true }, tint = MaintGood.copy(alpha = 0.45f)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Luggage, null, Modifier.size(30.dp), tint = MaintGood)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.jr_title), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.trips_row_km, fmt1(j.km).removeSuffix(".0")) + "  ·  " + stringResource(R.string.jr_time, j.totalMin / 60, j.totalMin % 60) + "  ·  " +
                        androidx.compose.ui.res.pluralStringResource(R.plurals.jr_rests, j.rests.size, j.rests.size),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The journey in full: distance, time, breaks, fuel, cost, driving score, the engine's highest temperature; and a text to share. */
@Composable
private fun JourneyDialog(j: com.sharkaawy.carlauncher.shared.Journey, onClose: () -> Unit) {
    val price by Hub.fuelPrice.collectAsStateWithLifecycle()
    val currency by Hub.currency.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val cost = TripsCsv.cost(j.liters, price)
    val day = com.sharkaawy.carlauncher.shared.Days.of(j.start.take(10))?.let { dayText(it, "EEEE d MMMM") } ?: j.start.take(10)
    val figures = listOfNotNull(
        stringResource(R.string.unit_km) to fmt1(j.km).removeSuffix(".0"),
        stringResource(R.string.jr_total) to "%d:%02d".format(j.totalMin / 60, j.totalMin % 60),
        stringResource(R.string.jr_drive) to "%d:%02d".format(j.driveMin / 60, j.driveMin % 60),
        j.liters?.let { stringResource(R.string.home_m_liters) to fmt1(it) },
        cost?.let { (if (currency.isBlank()) stringResource(R.string.home_m_cost) else curSign(currency)) to fmt1(it) },
        j.eco?.let { stringResource(R.string.trips_stat_eco) to it.toString() },
    )
    val restLines = j.rests.map { (at, min) -> stringResource(R.string.jr_rest_line, at, min) }
    val engine = j.maxCoolant?.let { stringResource(R.string.jr_engine, it) }
    val shareText = (listOf(stringResource(R.string.jr_title) + " · " + day, j.start.drop(11).take(5) + " – " + j.end.drop(11).take(5)) +
        figures.map { "${it.first}: ${it.second}" } + restLines + listOfNotNull(engine)).joinToString("\n")
    AlertDialog(
        onDismissRequest = onClose,
        title = { Column { Text(stringResource(R.string.jr_title)); Text(day + "  ·  " + j.start.drop(11).take(5) + " – " + j.end.drop(11).take(5), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                figures.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (label, value) ->
                            Column(Modifier.weight(1f).background(PhoneColors.veil(0x14), androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Text(androidx.compose.ui.res.pluralStringResource(R.plurals.jr_rests, j.rests.size, j.rests.size), fontWeight = FontWeight.Bold, color = Orange1)
                restLines.forEach { Text("• $it", fontSize = 14.sp) }
                engine?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = {
            Button({
                runCatching {
                    ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, shareText), null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text(stringResource(R.string.jr_share)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.trips_settings_done)) } },
    )
}

/** The car's own notifications on this phone: service coming due, and last month's report. */
@Composable
private fun CarNotesSettings() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var maint by remember { mutableStateOf(CarNotes.maintOn(ctx)) }
    var month by remember { mutableStateOf(CarNotes.monthOn(ctx)) }
    CarNotesContent(maint, month, { maint = it; CarNotes.setMaintOn(ctx, it) }, { month = it; CarNotes.setMonthOn(ctx, it) })
}

@Composable
internal fun CarNotesContent(maint: Boolean, month: Boolean, onMaint: (Boolean) -> Unit, onMonth: (Boolean) -> Unit) {
    NoteRow(maint, R.string.notes_maint, R.string.notes_maint_hint, onMaint)
    NoteRow(month, R.string.notes_month, R.string.notes_month_hint, onMonth)
}

@Composable
private fun NoteRow(on: Boolean, title: Int, hint: Int, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(stringResource(hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(on, set)
    }
}
