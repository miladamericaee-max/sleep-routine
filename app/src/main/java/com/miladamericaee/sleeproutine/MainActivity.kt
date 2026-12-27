package com.miladamericaee.sleeproutine

import android.app.TimePickerDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

private val Ink = Color(0xFF142C36)
private val Mint = Color(0xFFBCE9D6)
private val Canvas = Color(0xFFF5F7F6)
private const val DAY_MS = 86_400_000L
private const val TRIAL_MS = 7L * DAY_MS

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("sleep_routine", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Ink, secondary = Color(0xFF39836A), background = Canvas, surface = Color.White)) {
                SleepRoutineApp(prefs)
            }
        }
    }
}

private fun minutesOf(value: String): Int {
    val p = value.split(":")
    return (p[0].toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
}
private fun clock(value: Int): String {
    val v = ((value % 1440) + 1440) % 1440
    return String.format(Locale.US, "%02d:%02d", v / 60, v % 60)
}
private fun distance(from: Int, to: Int): Int {
    var d = (to - from + 1440) % 1440
    if (d > 720) d -= 1440
    return d
}
private fun moveToward(from: Int, to: Int, amount: Int): Int {
    val d = distance(from, to)
    if (abs(d) <= amount) return to
    return from + if (d > 0) amount else -amount
}
private fun sleepLength(bed: Int, wake: Int): Int {
    val d = (wake - bed + 1440) % 1440
    return if (d == 0) 1440 else d
}

@Composable
private fun SleepRoutineApp(prefs: android.content.SharedPreferences) {
    var bed by remember { mutableStateOf(prefs.getString("bed", "23:00") ?: "23:00") }
    var wake by remember { mutableStateOf(prefs.getString("wake", "07:00") ?: "07:00") }
    var target by remember { mutableStateOf(prefs.getString("target", "07:00") ?: "07:00") }
    var pace by remember { mutableIntStateOf(prefs.getInt("pace", 30)) }
    var startedAt by remember { mutableLongStateOf(prefs.getLong("started_at", 0L)) }
    var baseWake by remember { mutableIntStateOf(prefs.getInt("base_wake", minutesOf(wake))) }
    var duration by remember { mutableIntStateOf(prefs.getInt("duration", sleepLength(minutesOf(bed), minutesOf(wake)))) }
    var refresh by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    fun save() {
        prefs.edit().putString("bed", bed).putString("wake", wake).putString("target", target)
            .putInt("pace", pace).putLong("started_at", startedAt).putInt("base_wake", baseWake)
            .putInt("duration", duration).apply()
        refresh++
    }
    fun chooseTime(initial: String, result: (String) -> Unit) {
        val p = initial.split(":")
        TimePickerDialog(ctx, { _, h, m -> result(String.format(Locale.US, "%02d:%02d", h, m)) },
            p[0].toIntOrNull() ?: 7, p.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
    }

    val trialStart = prefs.getLong("trial_start", 0L)
    val hasPlan = startedAt > 0L
    val expired = trialStart > 0L && System.currentTimeMillis() - trialStart >= TRIAL_MS
    if (expired) {
        PaywallScreen()
    } else if (!hasPlan) {
        SetupScreen(
            bed, wake, target, pace,
            onBed = { bed = it }, onWake = { wake = it }, onTarget = { target = it }, onPace = { pace = it },
            onPick = { value, callback -> chooseTime(value, callback) },
            onStart = {
                duration = sleepLength(minutesOf(bed), minutesOf(wake))
                baseWake = minutesOf(wake)
                startedAt = System.currentTimeMillis()
                if (trialStart == 0L) prefs.edit().putLong("trial_start", startedAt).apply()
                save()
            }
        )
    } else {
        val day = ((System.currentTimeMillis() - startedAt) / DAY_MS).toInt().coerceAtLeast(0) + 1
        val plannedWake = moveToward(baseWake, minutesOf(target), pace * day)
        val plannedBed = plannedWake - duration
        val days = ceil(abs(distance(baseWake, minutesOf(target))).toDouble() / pace).toInt().coerceAtLeast(1)
        val progress = (day.toFloat() / days.toFloat()).coerceIn(0f, 1f)
        val marked = prefs.getBoolean("done_" + day, false)
        HomeScreen(
            day, days, clock(plannedWake), clock(plannedBed), target, pace, progress, marked,
            onDone = { prefs.edit().putBoolean("done_" + day, true).apply(); refresh++ },
            onActualWake = {
                chooseTime(wake) { actual ->
                    wake = actual
                    baseWake = minutesOf(actual)
                    bed = clock(baseWake - duration)
                    startedAt = System.currentTimeMillis()
                    save()
                }
            },
            onRestart = { baseWake = minutesOf(wake); startedAt = System.currentTimeMillis(); save() },
            onEdit = { startedAt = 0L; prefs.edit().putLong("started_at", 0L).apply(); refresh++ }
        )
    }
}

@Composable
private fun SetupScreen(
    bed: String, wake: String, target: String, pace: Int,
    onBed: (String) -> Unit, onWake: (String) -> Unit, onTarget: (String) -> Unit, onPace: (Int) -> Unit,
    onPick: (String, (String) -> Unit) -> Unit, onStart: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Canvas).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(8.dp))
        Text("روتینو", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("خوابت رو قدم‌به‌قدم تنظیم کن.", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("ساعت‌های فعلی و ساعت بیداری دلخواهت رو وارد کن.", color = Color.DarkGray, fontSize = 14.sp)
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Ink)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("۱. وضعیت خواب فعلی", color = Mint, fontWeight = FontWeight.Bold)
                Text("معمولاً چه ساعتی می‌خوابی و بیدار می‌شی؟", color = Color.White, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeChoice("ساعت خواب", bed, { onPick(bed, onBed) }, Modifier.weight(1f), true)
                    TimeChoice("ساعت بیداری", wake, { onPick(wake, onWake) }, Modifier.weight(1f), true)
                }
            }
        }
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("۲. ساعت بیداری هدف", color = Ink, fontWeight = FontWeight.Bold)
                TimeChoice("بیداری هدف", target, { onPick(target, onTarget) }, Modifier.fillMaxWidth(), false)
            }
        }
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("۳. سرعت تغییر روزانه", color = Ink, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 45, 60).forEach { n ->
                        FilterChip(selected = pace == n, onClick = { onPace(n) }, label = { Text(if (n == 60) "۱ ساعت" else n.toString() + " دقیقه", fontSize = 11.sp) })
                    }
                }
            }
        }
        val minutes = sleepLength(minutesOf(bed), minutesOf(wake))
        Text(
            if (minutes < 420) "توجه: مدت خواب فعلی کمتر از ۷ ساعت است. برنامه این مدت را کوتاه‌تر نمی‌کند؛ بهتر است کمبود خواب را هم در نظر بگیری."
            else "مدت خواب فعلی: " + (minutes / 60) + " ساعت و " + (minutes % 60) + " دقیقه. برنامه تلاش می‌کند این مدت را حفظ کند.",
            color = if (minutes < 420) Color(0xFF9A5B00) else Color.DarkGray, fontSize = 12.sp
        )
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
            Text("ساخت برنامه خواب", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Text("۷ روز استفاده رایگان از زمان ساخت اولین برنامه", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TimeChoice(label: String, value: String, onClick: () -> Unit, modifier: Modifier, dark: Boolean) {
    Column(modifier) {
        Text(label, color = if (dark) Color(0xFFD4E4E2) else Color.Gray, fontSize = 12.sp)
        Spacer(Modifier.height(5.dp))
        Surface(modifier = Modifier.fillMaxWidth().clickable { onClick() }, shape = RoundedCornerShape(13.dp), color = if (dark) Color(0xFF25434D) else Color(0xFFF0F4F2)) {
            Text(value, Modifier.padding(vertical = 13.dp, horizontal = 12.dp), color = if (dark) Color.White else Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomeScreen(
    day: Int, total: Int, wake: String, bed: String, target: String, pace: Int, progress: Float, marked: Boolean,
    onDone: () -> Unit, onActualWake: () -> Unit, onRestart: () -> Unit, onEdit: () -> Unit
) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Canvas).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("روتینو", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("۷ روز رایگان", color = Color(0xFF39836A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text("برنامه خواب تو", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Ink)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("برنامه روز " + day, color = Mint, fontWeight = FontWeight.Bold)
                Text("ساعت بیداری پیشنهادی", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
                Text(wake, color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold)
                Text("زمان پیشنهادی خواب: " + bed, color = Color.White, fontSize = 14.sp)
                HorizontalDivider(color = Color.White.copy(alpha = .2f))
                Text("هدف: " + target + "  •  تغییر روزانه: " + if (pace == 60) "۱ ساعت" else pace.toString() + " دقیقه", color = Mint, fontSize = 12.sp)
            }
        }
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("پیشرفت تا هدف", color = Ink, fontWeight = FontWeight.Bold)
                    Text(day.toString() + " از " + total + " روز", color = Color.Gray, fontSize = 12.sp)
                }
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp))
                Text("هر روز ساعت بیداری به‌اندازه انتخابی تو به هدف نزدیک می‌شه.", color = Color.Gray, fontSize = 12.sp)
            }
        }
        Button(onClick = onActualWake, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
            Text("ثبت ساعت واقعی بیداری و تنظیم مجدد", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth(), enabled = !marked, shape = RoundedCornerShape(16.dp)) {
            Text(if (marked) "برنامه امروز ثبت شد ✓" else "امروز طبق برنامه بیدار شدم")
        }
        OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Text("شروع دوباره برنامه")
        }
        Text("اگر یک روز نتونستی طبق برنامه بیدار بشی، ساعت واقعی رو ثبت کن. برنامه از همون ساعت دوباره محاسبه می‌شه و سرعت انتخابی حفظ می‌شه.", color = Color.Gray, fontSize = 12.sp)
        TextButton(onClick = onEdit, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("ویرایش تنظیمات اولیه") }
        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("شروع دوباره؟") },
                text = { Text("برنامه از ساعت بیداری ثبت‌شده فعلی دوباره شروع می‌شه.") },
                confirmButton = { TextButton(onClick = { onRestart(); confirm = false }) { Text("شروع دوباره") } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("انصراف") } }
            )
        }
    }
}

@Composable
private fun PaywallScreen() {
    Column(Modifier.fillMaxSize().background(Ink).padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("روتینو", color = Mint, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))
        Text("۷ روز آزمایشی تو تموم شده", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text("برای ادامه استفاده، نسخه کامل رو تهیه کن. برنامه و اطلاعاتت روی گوشی حفظ شده.", color = Color.White.copy(alpha = .8f), textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("خرید نسخه کامل به‌زودی") }
        Text("پرداخت هنوز به درگاه متصل نشده؛ این صفحه فعلاً نمایشی است.", color = Color.White.copy(alpha = .6f), fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}
