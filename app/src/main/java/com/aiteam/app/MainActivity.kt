package com.aiteam.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8B9CFF), background = Color(0xFF0D111B), surface = Color(0xFF171E2B))) { AITeamApp() } }
    }
}

class TeamViewModel(private val repo: ChatRepository) : ViewModel() {
    var chats by mutableStateOf(repo.chats()); private set
    var activeId by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf(""); private set
    var selected by mutableStateOf(setOf(Provider.OPENAI, Provider.CLAUDE, Provider.GEMINI))
    var reviewRounds by mutableIntStateOf(1)
    private val api = TeamApi()
    val active: TeamChat? get() = chats.firstOrNull { it.id == activeId }

    fun newChat() { val c = TeamChat(title = "محادثة جديدة"); chats = (listOf(c) + chats).toMutableList(); activeId = c.id; persist() }
    fun open(id: String) { activeId = id }
    fun home() { activeId = null }
    fun updateSelection(p: Provider, on: Boolean) { selected = if (on) selected + p else selected - p }
    fun setRounds(n: Int) { reviewRounds = n.coerceIn(0, 2) }
    fun saveConfig(p: Provider, key: String, model: String) { repo.saveConfig(p, key, model); status = "تم حفظ إعدادات ${p.title}." }
    fun config(p: Provider) = repo.config(p)
    private fun persist() { repo.saveChats(chats) }

    fun send(text: String) {
        val chat = active ?: return
        if (text.isBlank() || busy) return
        if (selected.isEmpty()) { status = "اختر نموذجاً واحداً على الأقل."; return }
        chat.messages.add(ChatMessage(speaker = "أنت", text = text.trim()))
        chat.updatedAt.let { }
        if (chat.messages.size == 1) chat.title = text.trim().take(36)
        persist(); busy = true; status = "الفريق يناقش رسالتك…"
        viewModelScope.launch {
            try {
                val transcript = StringBuilder("أنت المدير. أنت ضمن غرفة نقاش جماعية مع النماذج الأخرى. اقرأ سجل النقاش كاملاً، وقدم إجابة مفيدة ومباشرة. لا تدّعِ أنك قرأت رسالة غير موجودة.\n\n")
                transcript.append(renderTranscript(chat.messages))
                val first = selected.toList().map { p -> p to runCatching { api.ask(p, repo.config(p), transcript.toString()) } }
                first.forEach { (p, result) ->
                    val answer = result.getOrElse { "تعذّر الرد: ${it.message ?: "خطأ غير معروف"}" }
                    chat.messages.add(ChatMessage(speaker = p.title, text = answer)); persist(); chats = chats.toMutableList()
                }
                repeat(reviewRounds) { round ->
                    val snapshot = renderTranscript(chat.messages)
                    val reviewPrompt = "أنت ${"عضو في فريق AI TEAM"}. هذه غرفة جماعية وجميع الردود أدناه مرئية لك. راجع إجابات زملائك، واذكر ما توافق عليه وما يحتاج تصحيحاً، ثم قدم خلاصة محسنة. لا تكرر كلامك السابق بلا إضافة. هذه جولة مراجعة ${round + 1}.\n\n$snapshot"
                    selected.toList().forEach { p ->
                        val result = runCatching { api.ask(p, repo.config(p), reviewPrompt) }
                        chat.messages.add(ChatMessage(speaker = "${p.title} · مراجعة", text = result.getOrElse { "تعذرت المراجعة: ${it.message}" })); persist(); chats = chats.toMutableList()
                    }
                }
                status = "انتهى النقاش. كل الردود محفوظة في الغرفة."
            } catch (e: Exception) { status = e.message ?: "حدث خطأ أثناء النقاش." }
            finally { busy = false; persist(); chats = chats.toMutableList() }
        }
    }
    private fun renderTranscript(messages: List<ChatMessage>) = messages.joinToString("\n\n") { "[${it.speaker}]\n${it.text}" }
}

@Composable fun AITeamApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val vm: TeamViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = TeamViewModel(ChatRepository(context.applicationContext)) as T
    })
    var settings by remember { mutableStateOf(false) }
    when {
        settings -> SettingsScreen(vm, onBack = { settings = false })
        vm.active != null -> ChatScreen(vm, onBack = vm::home)
        else -> HomeScreen(vm, onSettings = { settings = true })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun HomeScreen(vm: TeamViewModel, onSettings: () -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("AI TEAM", fontWeight = FontWeight.Bold) }, actions = { IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "الإعدادات") } }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = vm::newChat, icon = { Icon(Icons.Default.Add, null) }, text = { Text("محادثة جديدة") }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(18.dp)) {
            Text("غرفة الفريق", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("أنت المدير · Claude نائب المدير · ChatGPT وGemini مطوّران", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Provider.entries.forEach { p -> Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Text("●", color = Color(0xFF5BC99A)); Spacer(Modifier.width(10.dp)); Text(p.title, fontWeight = FontWeight.SemiBold); Spacer(Modifier.weight(1f)); Text(if (vm.config(p).apiKey.isBlank()) "غير مربوط" else "مُعدّ", color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            Spacer(Modifier.height(18.dp)); Text("المحادثات السابقة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            LazyColumn { items(vm.chats, key = { it.id }) { chat -> Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), onClick = { vm.open(chat.id) }) { Column(Modifier.padding(14.dp)) { Text(chat.title, fontWeight = FontWeight.Medium); Text("${chat.messages.size} رسالة", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) } } } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ChatScreen(vm: TeamViewModel, onBack: () -> Unit) {
    var input by remember { mutableStateOf("") }
    val chat = vm.active ?: return
    Scaffold(topBar = { TopAppBar(title = { Text(chat.title, maxLines = 1) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "رجوع") } }, actions = { TextButton(onClick = { /* settings handled from home */ }) { Text("غرفة جماعية") } }) },
        bottomBar = { Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).imePadding().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Provider.entries.forEach { p -> FilterChip(selected = p in vm.selected, onClick = { vm.updateSelection(p, p !in vm.selected) }, label = { Text(when(p) { Provider.OPENAI -> "GPT"; Provider.CLAUDE -> "Claude"; Provider.GEMINI -> "Gemini" }) }, modifier = Modifier.padding(end = 4.dp)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f), placeholder = { Text("اكتب للفريق كله…") }, maxLines = 4)
                IconButton(enabled = !vm.busy && input.isNotBlank(), onClick = { val value = input; input = ""; vm.send(value) }) { Icon(Icons.Default.Send, "إرسال") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("جولات المراجعة: "); (0..2).forEach { n -> TextButton(onClick = { vm.setRounds(n) }) { Text("$n", fontWeight = if (vm.reviewRounds == n) FontWeight.Bold else FontWeight.Normal) } } }
        } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(chat.messages, key = { it.id }) { msg ->
                    val mine = msg.speaker == "أنت"
                    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = if (mine) Color(0xFF263653) else MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(12.dp)) { Text(msg.speaker, fontWeight = FontWeight.Bold, color = if (mine) Color(0xFFB9C8FF) else MaterialTheme.colorScheme.primary); Spacer(Modifier.height(5.dp)); Text(msg.text) }
                    }
                }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (vm.status.isNotBlank()) Text(vm.status, Modifier.padding(horizontal = 14.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun SettingsScreen(vm: TeamViewModel, onBack: () -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("إعدادات النماذج") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "رجوع") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            item { Text("اربط كل نموذج بمفتاح API الخاص به. لا تشارك المفاتيح مع أحد.", color = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.height(12.dp)) }
            items(Provider.entries) { p -> ProviderSettings(p, vm) }
            item { Spacer(Modifier.height(12.dp)); Text("تنبيه: تخزين المفاتيح مشفّر باستخدام Android Keystore، لكن الأفضل أمنياً استخدام خادم وسيط خاص بك. استخدام واجهات API قد يترتب عليه رسوم من الشركات.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable private fun ProviderSettings(provider: Provider, vm: TeamViewModel) {
    val initial = vm.config(provider)
    var key by remember(provider) { mutableStateOf(initial.apiKey) }
    var model by remember(provider) { mutableStateOf(initial.model) }
    var showKey by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(provider.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(), label = { Text("مفتاح API") }, singleLine = true, visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "إخفاء" else "إظهار") } })
            OutlinedTextField(value = model, onValueChange = { model = it }, modifier = Modifier.fillMaxWidth(), label = { Text("معرّف النموذج") }, singleLine = true)
            Button(onClick = { vm.saveConfig(provider, key, model) }, modifier = Modifier.align(Alignment.End)) { Text("حفظ") }
        }
    }
}
