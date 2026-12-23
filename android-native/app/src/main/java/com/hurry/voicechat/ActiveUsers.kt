package com.hurry.voicechat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit

data class ActiveUserNative(val accountId:String,val name:String,val image:String,val country:String="",val level:Int=0,val gender:String="")

// Persist resolved countries locally with no expiry so reopening the sheet or
// restarting the app does not trigger the same profile lookup again.
internal object ActiveUsersCountryCache {
 private const val PREFS = "active_users_country_cache"
 private const val EMPTY_COUNTRY = "__zyora_country_not_available__"
 private const val EMPTY_COUNTRY_TTL_MS = 6L * 60L * 60L * 1000L

 fun get(context:Context,accountId:String):String? {
  if(accountId.isBlank()) return null
  val prefs = context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
  val cached = prefs.getString(accountId,null) ?: return null
  if (cached == EMPTY_COUNTRY) {
   val checkedAt = prefs.getLong("$accountId:checked_at",0L)
   if (System.currentTimeMillis() - checkedAt < EMPTY_COUNTRY_TTL_MS) return ""
   prefs.edit().remove(accountId).remove("$accountId:checked_at").apply()
   return null
  }
  return cached.takeIf { it.isNotBlank() }
 }

 fun put(context:Context,accountId:String,country:String) {
  if(accountId.isBlank()) return
  val editor = context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
  if(country.isBlank()) {
   // Remember a genuine empty result briefly; otherwise every 2.5s roster
   // refresh can repeat the same remote profile lookup for this account.
   editor.putString(accountId,EMPTY_COUNTRY)
    .putLong("$accountId:checked_at",System.currentTimeMillis())
  } else {
   editor.putString(accountId,country).remove("$accountId:checked_at")
  }
  editor.apply()
 }
}

@Composable
fun ActiveUsers(
 isOpen:Boolean,
 onClose:()->Unit,
 roomUsers:List<ActiveUserNative>,
 roomOwnerId:String,
 roomAdminIds:List<String> = emptyList(),
 onOpenProfile:(ActiveUserNative)->Unit,
 onCopyUserId:(String)->Unit,
 inviteMode:Boolean=false,
 excludedAccountIds:Set<String> = emptySet(),
 onInvite:(ActiveUserNative)->Unit={}
){
 if(!isOpen)return
 val context = LocalContext.current
 var countryByUser by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
 // Key lookups by stable membership/country data, not the roster object itself.
 // The socket refresh replaces roster objects frequently; using the whole list
 // cancelled in-flight lookups and could start the same HTTP requests again.
 val countryLookupKey = roomUsers.asSequence()
  .filter { it.accountId.isNotBlank() }
  .distinctBy { it.accountId }
  .sortedBy { it.accountId }
  .map { it.accountId to it.country }
  .toList()
 LaunchedEffect(countryLookupKey) {
  // Resolve member countries concurrently with a small cap. Existing successful
  // and briefly negative-cached results prevent repeated profile requests.
  val profiles = kotlinx.coroutines.coroutineScope {
   val limiter = kotlinx.coroutines.sync.Semaphore(4)
   roomUsers.asSequence().filter { it.accountId.isNotBlank() }.distinctBy { it.accountId }.toList().map { user ->
    async(kotlinx.coroutines.Dispatchers.IO) {
     limiter.withPermit {
      val country = if (user.accountId.trim() == "1001") "Singapore" else ActiveUsersCountryCache.get(context,user.accountId) ?: runCatching {
       loadRoomProfileCountry(context, user.accountId, user.name, user.image, user.country)
      }.getOrDefault(user.country).also { ActiveUsersCountryCache.put(context,user.accountId,it) }
      user.accountId to country
     }
    }
   }.awaitAll().toMap()
  }
  countryByUser = profiles
 }
 Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter){
  Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.30f)).clickable(onClick=onClose))
  Column(
   Modifier.fillMaxWidth().fillMaxHeight(.48f)
    .clip(RoundedCornerShape(topStart=15.dp,topEnd=15.dp))
    .background(Color(0xEB000000))
  ){
   Text(if(inviteMode) "Invite User" else "Active Users",modifier=Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,top=16.dp,bottom=8.dp),textAlign=TextAlign.Center,fontSize=16.sp,fontWeight=FontWeight.Bold,color=Color.White)
   // Keep sorting/filtering out of recompositions caused by country lookup updates.
   val visibleUsers = remember(roomUsers, roomOwnerId, excludedAccountIds) {
    roomUsers.asSequence()
     .filter { it.accountId.isNotBlank() && it.accountId !in excludedAccountIds }
     .distinctBy { it.accountId }
     .sortedWith(compareBy<ActiveUserNative> { if (it.accountId == roomOwnerId) 0 else 1 }.thenBy { it.name.lowercase() })
     .toList()
   }
   LazyColumn(
    Modifier.weight(1f).fillMaxWidth(),
    contentPadding=PaddingValues(start=12.dp,end=12.dp,top=4.dp,bottom=12.dp),
    verticalArrangement=Arrangement.spacedBy(8.dp)
   ){
    items(visibleUsers,key={it.accountId}){ user ->
     Row(
      Modifier.fillMaxWidth().then(if(inviteMode) Modifier else Modifier.clickable { onOpenProfile(user) }).padding(horizontal=4.dp),
      verticalAlignment=Alignment.CenterVertically
     ){
      AsyncImage(
       model=user.image.ifBlank{"https://zyora-group-voice-chat.onrender.com/default-avatar.png"},
       contentDescription=user.name,
       modifier=Modifier.size(38.dp).clip(CircleShape),
       contentScale=ContentScale.Crop
      )
      Column(Modifier.weight(1f).padding(start=9.dp)){
       Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)){
        Text(user.name.ifBlank{"User"},fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Color.White,maxLines=1,softWrap=false,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if(user.accountId==roomOwnerId){
         AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_235537.png",contentDescription="Owner",contentScale=ContentScale.Fit,
          modifier=Modifier.height(16.dp).width(36.dp))
        } else if(user.accountId in roomAdminIds) {
         AsyncImage(model=ROOM_ADMIN_TAG,contentDescription="Room Admin",contentScale=ContentScale.Fit,
          modifier=Modifier.height(16.dp).width(36.dp))
        }
       }
       Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
        val country = countryByUser[user.accountId].orEmpty()
        // Keep the flag slot reserved so Lv.1 never shifts when a profile has no country.
        Box(Modifier.width(18.dp).height(18.dp),contentAlignment=Alignment.Center) {
         if(country.isNotBlank()) CountryFlagImage(country, Modifier.size(18.dp, 12.dp))
        }
        Box(Modifier.height(16.dp).width(36.dp),contentAlignment=Alignment.CenterEnd){
         AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/" + zyoraLevelBadgeAsset(user.level),contentDescription="Level",
          contentScale=ContentScale.FillBounds,modifier=Modifier.fillMaxSize(),colorFilter=zyoraLevelColorFilter(user.level))
         Text("Lv." + user.level,color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold,modifier=Modifier.offset(x=2.dp,y=(-3).dp).padding(end=5.dp))
        }
       }
      }
      if(inviteMode) {
       AsyncImage(
        model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261107_153857.png",
        contentDescription="Invite",
        modifier=Modifier.size(width=58.dp, height=30.dp).clickable { onInvite(user) },
        contentScale=ContentScale.Fit
       )
      }
     }
    }
    if(visibleUsers.isEmpty()){
     item { Text("No active users",modifier=Modifier.fillMaxWidth().padding(18.dp),textAlign=TextAlign.Center,fontSize=12.sp,color=Color.White.copy(alpha=.65f)) }
    }
   }
  }
 }
}

// Build the ISO lookup once instead of allocating/scanning the full country list
// every time an active-user row is recomposed.
private val roomCountryIsoCodes by lazy { java.util.Locale.getISOCountries().toSet() }
private val roomCountryDisplayNames by lazy {
 java.util.Locale.getISOCountries().associate { code ->
  java.util.Locale("", code).displayCountry.lowercase() to code
 }
}
private val roomCountryAliases = mapOf(
 "india" to "IN", "indian" to "IN",
 "united states" to "US", "united states of america" to "US", "usa" to "US", "us" to "US",
 "united kingdom" to "GB", "uk" to "GB", "britain" to "GB", "england" to "GB",
 "pakistan" to "PK", "bangladesh" to "BD", "nepal" to "NP", "sri lanka" to "LK",
 "uae" to "AE", "united arab emirates" to "AE", "saudi arabia" to "SA",
 "canada" to "CA", "australia" to "AU", "turkey" to "TR", "türkiye" to "TR",
 "other" to ""
)

fun roomProfileCountryFlag(country: String): String {
 val raw = country.trim()
 if (raw.isBlank()) return ""
 val regionalIndicators = raw.codePoints().toArray().filter { it in 0x1F1E6..0x1F1FF }
 if (regionalIndicators.size >= 2) {
  return String(Character.toChars(regionalIndicators[0])) + String(Character.toChars(regionalIndicators[1]))
 }
 val normalized = raw.substringBefore("(").trim().lowercase()
 val code = roomCountryAliases[normalized]
  ?: raw.uppercase().takeIf { it.length == 2 && it in roomCountryIsoCodes }
  ?: roomCountryDisplayNames[normalized]
  ?: return ""
 if (code.isBlank()) return ""
 return code.map { String(Character.toChars(0x1F1E6 + it.code - 65)) }.joinToString("")
}
