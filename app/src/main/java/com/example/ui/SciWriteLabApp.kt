package com.example.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider

private val Ink = Color(0xFF142D3B)
private val Teal = Color(0xFF087F83)
private val Mint = Color(0xFFE5F5F1)
private val Paper = Color(0xFFF5F8F7)
private val Muted = Color(0xFF71818A)
private val Gold = Color(0xFFE6B75A)

private data class Week(val number: Int, val title: String, val subtitle: String, val lesson: String, val task: String)
private val weeks = listOf(
    Week(1, "مدخل إلى التواصل العلمي", "كيف نحول المعرفة إلى قصة؟", "الجمهور المستهدف، تبسيط المصطلحات، والفرق بين البحث والتواصل العلمي.", "اشرح فكرة علمية بلغة بسيطة في 150 كلمة."),
    Week(2, "البحث والتحقق من المصادر", "من أين تأتي المعلومة الموثوقة؟", "البحث عن الأوراق العلمية وقراءة الملخص والتحقق من المؤلف والتاريخ والنتائج.", "اختر خبراً علمياً وحدد مصدره الأصلي وثلاث نقاط تحتاج إلى تحقق."),
    Week(3, "كتابة المقال القصصي", "Feature Article", "بناء مقدمة جذابة، اختيار زاوية إنسانية، ترتيب الأفكار، واستخدام الاقتباسات بدقة.", "اكتب مخطط مقال قصصي من عنوان ومقدمة وخمسة محاور."),
    Week(4, "الخبر العلمي", "Science News", "العنوان الدقيق، أهم معلومة أولاً، ماذا حدث؟ ولماذا يهم؟ وكيف نضع النتائج في سياقها؟", "حرر خبراً علمياً من 250 كلمة اعتماداً على ورقة بحثية."),
    Week(5, "مقال الرأي العلمي", "Opinion Editorial", "صياغة أطروحة واضحة، بناء الحجة، عرض الأدلة، والاعتراف بحدود الرأي.", "اكتب مقال رأي من 400 كلمة مع ثلاثة أدلة موثوقة."),
    Week(6, "التحرير والأسلوب", "من المسودة إلى النص المنشور", "تحسين الوضوح والإيقاع، حذف الحشو، تدقيق الأرقام، ومراجعة اللغة والعناوين.", "حرر مسودة سابقة وسجل أهم خمسة تغييرات."),
    Week(7, "أخلاقيات النشر والتواصل", "الدقة والمسؤولية", "التعامل مع عدم اليقين، تجنب المبالغة، نسب الأفكار، الاقتباس، وتصحيح الأخطاء.", "راجع نصاً علمياً وحدد مخاطر التهويل أو التضليل."),
    Week(8, "مشروع التخرج والنشر", "ابنِ ملفك المهني", "اختيار أفضل عمل، كتابة نبذة الكاتب، تجهيز الملف للنشر، وبناء معرض أعمال.", "جهز النسخ النهائية من الأنواع الثلاثة وملف إنجازاتك.")
)
private enum class Tab(val title: String) { HOME("الرئيسية"), COURSE("المنهج"), WRITE("الكتابة"), AI("المساعد"), PROFILE("ملفي") }

@Composable
fun SciWriteLabApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sciwrite_lab", Context.MODE_PRIVATE) }
    var tab by remember { mutableStateOf(Tab.HOME) }
    var selectedWeek by remember { mutableIntStateOf(1) }
    var lessonOpen by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(prefs.getString("title", "") ?: "") }
    var body by remember { mutableStateOf(prefs.getString("body", "") ?: "") }
    var kind by remember { mutableStateOf(prefs.getString("kind", "مقال قصصي") ?: "مقال قصصي") }
    var saved by remember { mutableStateOf(prefs.getBoolean("saved", false)) }
    var report by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(prefs.getStringSet("done", emptySet())?.toSet() ?: emptySet()) }

    MaterialTheme(colorScheme = lightColorScheme(primary = Teal, secondary = Gold, background = Paper, surface = Color.White, onSurface = Ink)) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Rtl) {
            Scaffold(
                containerColor = Paper,
                topBar = { TopBar() },
                bottomBar = {
                    NavigationBar(containerColor = Color.White) {
                        Tab.values().forEach { item ->
                            val icon = when (item) {
                                Tab.HOME -> Icons.Default.Home
                                Tab.COURSE -> Icons.Default.MenuBook
                                Tab.WRITE -> Icons.Default.EditNote
                                Tab.AI -> Icons.Default.AutoAwesome
                                Tab.PROFILE -> Icons.Default.Person
                            }
                            NavigationBarItem(selected = tab == item, onClick = { tab = item; lessonOpen = false }, icon = { Icon(icon, null) }, label = { Text(item.title, fontSize = 10.sp) })
                        }
                    }
                }
            ) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) {
                    when (tab) {
                        Tab.HOME -> Home(done.size, { tab = Tab.COURSE }, { tab = Tab.WRITE })
                        Tab.COURSE -> if (lessonOpen) {
                            Lesson(weeks[selectedWeek - 1], done.contains(selectedWeek.toString()), { lessonOpen = false }) {
                                done = done + selectedWeek.toString()
                                prefs.edit().putStringSet("done", done).apply()
                            }
                        } else Course(done) { selectedWeek = it; lessonOpen = true }
                        Tab.WRITE -> Writing(title, body, kind, saved, report,
                            { title = it; saved = false }, { body = it; saved = false }, { kind = it; report = null },
                            {
                                prefs.edit().putString("title", title).putString("body", body).putString("kind", kind).putBoolean("saved", true).apply()
                                saved = true
                            }, { report = reviewText(title, body) })
                        Tab.AI -> AssistantScreen()
                        Tab.PROFILE -> Profile(done.size, title, body, saved, { tab = Tab.WRITE }, { tab = Tab.COURSE })
                    }
                }
            }
        }
    }
}

@Composable private fun TopBar() {
    Row(Modifier.fillMaxWidth().background(Color.White).padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Mint), Alignment.Center) { Icon(Icons.Default.Science, null, tint = Teal) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("SciWrite Lab", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("مختبر الكتابة والتواصل العلمي", color = Muted, fontSize = 11.sp)
        }
        Surface(color = Mint, shape = CircleShape) { Text("8 أسابيع", color = Teal, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable private fun Home(done: Int, course: () -> Unit, write: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(Brush.linearGradient(listOf(Color(0xFF123747), Teal))).padding(22.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text("SCIENCE • STORY • IMPACT", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("حوّل العلم إلى قصة\nتستحق أن تُروى.", color = Color.White, fontSize = 27.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold)
            Text("رحلتك لتصبح كاتباً ومتواصلاً علمياً تبدأ من هنا.", color = Color.White.copy(alpha = .85f), fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = course, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink), shape = RoundedCornerShape(12.dp)) { Text("ابدأ التعلّم") }
                OutlinedButton(onClick = write, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White), shape = RoundedCornerShape(12.dp)) { Text("اكتب الآن") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Stat("تقدمك", done.toString() + " / 8", Modifier.weight(1f))
            Stat("المدة", "شهران", Modifier.weight(1f))
            Stat("مشاريع", "03", Modifier.weight(1f))
        }
        Heading("مسار البرنامج", "من الأساسيات إلى مشروع التخرج")
        LinearProgressIndicator(progress = { done / 8f }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
        Text((done * 100 / 8).toString() + "% من المنهج مكتمل", color = Muted, fontSize = 11.sp)
        weeks.take(3).forEach { WeekCard(it, false) { course() } }
        NoteCard(Icons.Default.AutoAwesome, "تعلّم بالممارسة", "كل وحدة تنتهي بمهمة عملية تضيفها إلى ملف إنجازاتك.")
        NoteCard(Icons.Default.Lightbulb, "ملاحظة تعليمية", "المراجعة داخل التطبيق أولية؛ تحقق دائماً من الحقائق والمراجع بنفسك.")
    }
}

@Composable private fun Stat(label: String, value: String, modifier: Modifier) {
    Surface(modifier, color = Color.White, shape = RoundedCornerShape(17.dp), shadowElevation = 1.dp) {
        Column(Modifier.padding(12.dp)) {
            Text(label, color = Muted, fontSize = 10.sp)
            Text(value, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
    }
}
@Composable private fun Heading(title: String, sub: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold); Text(sub, color = Muted, fontSize = 11.sp) }
}
@Composable private fun WeekCard(week: Week, completed: Boolean, click: () -> Unit) {
    Surface(Modifier.fillMaxWidth().clickable(onClick = click), color = Color.White, shape = RoundedCornerShape(17.dp)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(39.dp).clip(CircleShape).background(Mint), Alignment.Center) { Text(week.number.toString().padStart(2, '0'), color = Teal, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { Text(week.title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold); Text(week.subtitle, color = Muted, fontSize = 10.sp) }
            Text("›", color = Teal, fontSize = 23.sp)
        }
    }
}
@Composable private fun NoteCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Surface(color = Mint, shape = RoundedCornerShape(17.dp)) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = Teal); Spacer(Modifier.width(10.dp))
            Column { Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text(body, color = Ink, fontSize = 11.sp, lineHeight = 17.sp) }
        }
    }
}

@Composable private fun Course(done: Set<String>, open: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Heading("المنهج التدريبي", "ثمانية أسابيع — دروس قصيرة ومهام قابلة للتطبيق")
        weeks.forEach { week ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Color.White).clickable { open(week.number) }.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الأسبوع " + week.number, color = Teal, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    if (done.contains(week.number.toString())) Text("مكتمل ✓", color = Teal, fontSize = 10.sp)
                }
                Text(week.title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(week.subtitle, color = Muted, fontSize = 11.sp)
                Text("المهمة: " + week.task, color = Ink, fontSize = 11.sp, lineHeight = 17.sp)
            }
        }
    }
}
@Composable private fun Lesson(week: Week, isDone: Boolean, back: () -> Unit, complete: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("‹ العودة إلى المنهج", color = Teal, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = back))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink).padding(20.dp)) {
            Text("الأسبوع " + week.number + " من 8", color = Gold, fontSize = 11.sp)
            Text(week.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(week.subtitle, color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
        }
        Heading("ماذا ستتعلم؟", "المحاور الأساسية لهذه الوحدة")
        Surface(color = Color.White, shape = RoundedCornerShape(17.dp)) { Text(week.lesson, Modifier.padding(18.dp), color = Ink, fontSize = 14.sp, lineHeight = 24.sp) }
        Heading("المهمة العملية", "طبّق ما تعلمته قبل الانتقال")
        Surface(color = Mint, shape = RoundedCornerShape(17.dp)) { Text(week.task, Modifier.padding(18.dp), color = Ink, fontSize = 14.sp, lineHeight = 23.sp) }
        Button(onClick = complete, enabled = !isDone, modifier = Modifier.fillMaxWidth().height(51.dp), shape = RoundedCornerShape(14.dp)) { Text(if (isDone) "تم إكمال الوحدة" else "وضع علامة: مكتملة") }
        Text("محتوى تعليمي مستقل من SciWrite Lab، وليس مادة رسمية من The Petri Dish.", color = Muted, fontSize = 10.sp)
    }
}

@Composable private fun Writing(title: String, body: String, kind: String, saved: Boolean, report: String?, onTitle: (String) -> Unit, onBody: (String) -> Unit, onKind: (String) -> Unit, save: () -> Unit, review: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("مختبر الكتابة", "اكتب مسودتك واحصل على مراجعة أولية")
        Text("نوع العمل", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("مقال قصصي", "خبر علمي", "مقال رأي").forEach { FilterChip(selected = kind == it, onClick = { onKind(it) }, label = { Text(it, fontSize = 10.sp) }) }
        }
        OutlinedTextField(title, onTitle, Modifier.fillMaxWidth(), label = { Text("عنوان المقال") }, singleLine = true, shape = RoundedCornerShape(14.dp))
        OutlinedTextField(body, onBody, Modifier.fillMaxWidth().height(245.dp), label = { Text("ابدأ الكتابة هنا...") }, placeholder = { Text("اكتب مقدمتك، اعرض الأدلة، ثم اشرح لماذا تهم هذه القصة للقارئ.") }, shape = RoundedCornerShape(15.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = save, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(5.dp)); Text("حفظ المسودة") }
            OutlinedButton(onClick = review, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(5.dp)); Text("راجع النص") }
        }
        if (saved) NoteCard(Icons.Default.CheckCircle, "تم حفظ المسودة", "يمكنك العودة إليها من صفحة ملفي.")
        report?.let {
            Surface(color = Color.White, shape = RoundedCornerShape(17.dp)) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("مراجعة أولية", color = Teal, fontWeight = FontWeight.Bold)
                    Text(it, color = Ink, fontSize = 12.sp, lineHeight = 20.sp)
                    Text("المراجعة تفحص الطول والبنية فقط؛ لا تتحقق من صحة المعلومات أو المصادر.", color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}
private fun reviewText(title: String, body: String): String {
    val words = body.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    val paragraphs = body.split(Regex("\\n\\s*\\n")).count { it.isNotBlank() }
    val checks = listOf(
        if (title.trim().length >= 12) "✓ العنوان واضح نسبياً." else "• اجعل العنوان أكثر تحديداً.",
        if (words >= 120) "✓ طول المسودة مناسب للمراجعة." else "• وسّع المسودة؛ عدد الكلمات الحالي: " + words,
        if (paragraphs >= 3) "✓ النص مقسم إلى فقرات." else "• قسّم النص إلى ثلاث فقرات أو أكثر.",
        if (Regex("https?://|doi|المراجع|reference", RegexOption.IGNORE_CASE).containsMatchIn(body)) "✓ توجد إشارة إلى مرجع." else "• أضف روابط للمصادر العلمية الأصلية."
    )
    return "عدد الكلمات: " + words + "\nعدد الفقرات: " + paragraphs + "\n\n" + checks.joinToString("\n")
}

@Composable private fun Profile(done: Int, title: String, body: String, saved: Boolean, write: () -> Unit, course: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Heading("ملف الإنجازات", "اجمع أعمالك وتابع جاهزيتك لمشروع التخرج")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink).padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(Icons.Default.WorkspacePremium, null, tint = Gold, modifier = Modifier.size(34.dp))
            Text("شهادة إتمام SciWrite Lab", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("أكمل الوحدات الثماني ومشاريع الكتابة المطلوبة لفتح أهلية الشهادة.", color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
            LinearProgressIndicator(progress = { done / 8f }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape), color = Gold)
            Text(done.toString() + " من 8 وحدات مكتملة", color = Color.White, fontSize = 11.sp)
            Button(onClick = course, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("متابعة المنهج") }
        }
        Heading("مسوداتك", "المحتوى المحفوظ على هذا الجهاز")
        if (saved && (title.isNotBlank() || body.isNotBlank())) {
            Surface(color = Color.White, shape = RoundedCornerShape(17.dp)) {
                Column(Modifier.padding(15.dp)) { Text(title.ifBlank { "مسودة بدون عنوان" }, color = Ink, fontWeight = FontWeight.Bold); Text(body.take(180), color = Muted, fontSize = 11.sp) }
            }
        } else Surface(color = Color.White, shape = RoundedCornerShape(17.dp)) { Text("لا توجد مسودات محفوظة بعد", Modifier.padding(18.dp), color = Muted) }
        OutlinedButton(onClick = write, modifier = Modifier.fillMaxWidth()) { Text("افتح مختبر الكتابة") }
        Text("الشهادة شهادة إتمام تعليمية ذاتية الإصدار، وليست شهادة جامعية أو اعتماداً دولياً.", color = Muted, fontSize = 10.sp)
    }
}
