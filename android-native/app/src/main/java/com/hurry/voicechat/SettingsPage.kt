package com.hurry.voicechat

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog

private val SettingsInk = Color(0xFF0F172A)
private val SettingsBody = Color(0xFF1E293B)
private val SettingsMuted = Color(0xFF94A3B8)
private val SettingsDivider = Color(0xFFF1F5F9)
private val PageBackgroundGrey = Color(0xFFF5F5F5) 
private val LogoutRed = Color(0xFFE53935)
private val DeleteOrangeIcon = Color(0xFFF05133)
// GradientBlue is kept just in case you need it later, but removed from Delete Account UI
private val GradientBlue = Color(0xFF0055FF) 

@Composable
fun SettingsPage(
    onBack: () -> Unit = {},
    onLogout: () -> Unit = {},
    languageCode: String = "en"
) {
    val settingsContext = LocalContext.current
    var showAbout by remember { mutableStateOf(false) }
    var showPrivacyPolicy by remember { mutableStateOf(false) }
    var showUserAgreement by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showLogoutConfirmDialog by remember { mutableStateOf(false) }
    var logoutRequested by remember { mutableStateOf(false) }

    // Let the confirmation Dialog fully detach before the authenticated screen tree
    // is removed. Wait for the dismissal window and two completed Compose frames so
    // pending layout/draw callbacks cannot target a detached LayoutNode during logout.
    LaunchedEffect(logoutRequested) {
        if (logoutRequested) {
            kotlinx.coroutines.delay(500)
            withFrameNanos { }
            withFrameNanos { }
            onLogout()
        }
    }

    // Dialog logic - Center Popup
    if (showDeleteConfirmDialog) {
        Dialog(onDismissRequest = { showDeleteConfirmDialog = false }) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Account Delete",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Are you sure? Do you want to delete your account Permanent",
                        fontSize = 15.sp,
                        color = Color(0xFF4B5563),
                        textAlign = TextAlign.Center,
                        lineHeight = 22.sp
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Cancel Button (Grey)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .background(Color(0xFFE5E7EB), RoundedCornerShape(8.dp))
                                .clickable { showDeleteConfirmDialog = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Cancel", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color(0xFF4B5563))
                        }
                        
                        // Confirm Button (Red)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .background(LogoutRed, RoundedCornerShape(8.dp))
                                .clickable { 
                                    showDeleteConfirmDialog = false
                                    // Add logic for account deletion here
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Confirm", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        }
                    }
                }
            }
        }
    }

    if (showLogoutConfirmDialog) {
        Dialog(onDismissRequest = { showLogoutConfirmDialog = false }) {
            Card(
                shape = RoundedCornerShape(6.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Logout", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Are you sure? do you want to logout your Account",
                        fontSize = 15.sp, color = Color(0xFF4B5563),
                        textAlign = TextAlign.Center, lineHeight = 22.sp
                    )
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier.weight(1f).height(44.dp)
                                .background(Color(0xFFE5E7EB), RoundedCornerShape(6.dp))
                                .clickable { showLogoutConfirmDialog = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Cancel", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color(0xFF4B5563))
                        }
                        Box(
                            Modifier.weight(1f).height(44.dp)
                                .background(LogoutRed, RoundedCornerShape(6.dp))
                                .clickable {
                                    showLogoutConfirmDialog = false
                                    logoutRequested = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Confirm", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        }
                    }
                }
            }
        }
    }

    // Privacy Policy
    if (showPrivacyPolicy) {
        Column(
            Modifier.fillMaxSize().background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Fixed Left Arrow & Safe Area
                Box(Modifier.size(32.dp).clickable { showPrivacyPolicy = false }, contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                        val stroke = 2.4.dp.toPx()
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.86f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.20f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.80f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
                Text(
                    "Privacy Policy",
                    color = Color(0xFF111827),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
            Text("Privacy Policy – Zyora Group Voice Chat", color = Color(0xFF111827), fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Effective Date: December 17, 2026 · Last Updated: December 17, 2026", color = Color(0xFF6B7280), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 22.dp))
            SettingsPrivacySection("1. Introduction", "Welcome to Zyora Group Voice Chat (\"Zyora\", \"we\", \"our\", or \"us\"). Zyora is a social party and group voice-chat application for adults to create profiles, join voice rooms, meet people, chat, and enjoy social entertainment features. This Privacy Policy explains how information is collected, used, stored, protected, and shared when you use Zyora. By accessing or using Zyora, you acknowledge that you have read this Privacy Policy.")
            SettingsPrivacySection("2. Age Requirement – 18+", "Zyora is intended exclusively for individuals who are at least 18 years old. People under 18 are not permitted to register for or use the service. By creating an account, you confirm that you are 18 or older. We may restrict or terminate accounts if we reasonably believe this requirement has been violated. If we become aware that an underage person has provided personal information, we will take appropriate steps to restrict the account and address the information in accordance with applicable law.")
            SettingsPrivacySection("3. Information We Collect", "Depending on the features you use, Zyora may collect or process: account information such as email address, username, account ID, registration and authentication details; profile information such as profile picture, nickname, gender or country if provided, and profile description; communication information such as chat messages, voice-room participation, interactions, and reports; virtual currency and transaction information such as coins, diamonds, gifts sent or received, recharge and purchase records, transaction references, and payment status; device and technical information such as device type, operating system, app version, technical identifiers, network information, diagnostics, and crash reports; and usage information such as features accessed, room participation, app activity, preferences, and interactions.")
            SettingsPrivacySection("4. How We Use Information", "We use information to create and manage accounts; authenticate users; provide voice rooms, messaging, and social features; maintain profiles; operate virtual gifts and in-app purchases; improve performance; provide support; prevent fraud, abuse, and unauthorized access; enforce community rules; and maintain the safety and reliability of Zyora.")
            SettingsPrivacySection("5. Microphone and Device Permissions", "Microphone access is used for live voice communication when you choose to participate in a voice room. Notifications may be used to deliver account updates, messages, and service notifications if enabled. Photos and media may be accessed when you choose to upload or change your profile picture or other supported content. You can manage applicable permissions in your device settings. Some features may not work without the relevant permission.")
            SettingsPrivacySection("6. Third-Party Services", "Zyora may work with trusted third-party service providers to support application functionality, account authentication, payment processing, communication, security, and service reliability. These providers may process limited information when necessary to deliver their services. We take reasonable steps to require responsible handling of information in accordance with applicable privacy and data-protection requirements. We do not sell your personal information.")
            SettingsPrivacySection("7. Information Sharing", "We do not sell, rent, or trade personal information for commercial purposes. Information may be shared with service providers needed to operate Zyora; to process purchases; when required by law or legal process; to investigate fraud or abuse; or to protect the rights, safety, and security of Zyora and its users. Information you choose to display publicly, such as your nickname, profile picture, and public profile details, may be visible to other users.")
            SettingsPrivacySection("8. Virtual Currency, Gifts and Cash Withdrawal", "Zyora is a social party and entertainment application. Coins, diamonds, gifts, and other virtual items are digital items intended for use within Zyora's supported features. Virtual coins, diamonds, and gifts are not real-world currency, deposits, or financial assets. Virtual items cannot be withdrawn, exchanged, or redeemed for cash or transferred to an external bank account or payment service. Virtual gifts are intended for entertainment and social interaction within Zyora. Purchases are subject to the applicable payment provider's terms and refund rules. Zyora is not a bank, financial institution, investment platform, or money-transfer service. Zyora does not provide real-money gambling or betting features.")
            SettingsPrivacySection("9. User Safety and Content Moderation", "We aim to maintain a safe and respectful community. We may review information relevant to reports and suspected violations of our community guidelines. We may restrict, suspend, or terminate accounts involved in harassment, fraud, abuse, or other prohibited conduct. Users can report inappropriate behavior through available in-app reporting or support channels.")
            SettingsPrivacySection("10. Data Storage and Security", "We use reasonable technical and organizational measures to protect information against unauthorized access, alteration, disclosure, loss, or misuse. Access is limited to authorized people and service providers who need the information to perform their responsibilities. No method of electronic storage or internet transmission can guarantee absolute security.")
            SettingsPrivacySection("11. Data Retention and Account Deletion", "We retain information for as long as reasonably necessary to provide the service, maintain accounts, meet legal obligations, resolve disputes, and protect users. You may request account deletion and deletion of associated personal information through the account-deletion feature, where available, or by contacting our support team. Some information may be retained where required by law or reasonably necessary for security, fraud prevention, or dispute resolution.")
            SettingsPrivacySection("12. Your Privacy Rights", "Depending on applicable law, you may have the right to request access to or correction of your personal information, request deletion of your account and associated information, ask questions about how information is processed, or withdraw device permissions. Contact us using the support details below to make a privacy request.")
            SettingsPrivacySection("13. Children's Privacy", "Zyora is exclusively intended for adults aged 18 and above and is not designed for or directed to children. We do not knowingly permit people under 18 to use the service. If we learn that an underage person has provided information, we will take appropriate steps in accordance with applicable law.")
            SettingsPrivacySection("14. International Data Processing", "Depending on the services used and your location, information may be processed or stored in countries other than your own. We take reasonable steps to respect applicable privacy and data-protection requirements when information is processed internationally.")
            SettingsPrivacySection("15. Changes to This Privacy Policy", "We may update this Privacy Policy to reflect changes to Zyora, our practices, or applicable legal requirements. We will publish the updated version and revise the Last Updated date. We encourage you to review the policy periodically.")
            SettingsPrivacySection("16. Contact and Support", "For questions, concerns, complaints, or requests about this Privacy Policy or your personal information, contact zyoralive90@gmail.com. Application: Zyora Group Voice Chat. Minimum age: 18+.")
            Spacer(Modifier.height(30.dp))
        }
        return
    }


    // User Agreement
    if (showUserAgreement) {
        Column(
            Modifier.fillMaxSize().background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(32.dp).clickable { showUserAgreement = false }, contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                        val stroke = 2.4.dp.toPx()
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.86f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.20f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.80f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
                Text("User Agreement", color = Color(0xFF111827), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
            }
            Text("User Agreement – Zyora Group Voice Chat", color = Color(0xFF111827), fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Effective Date: December 18, 2026 · Last Updated: December 18, 2026", color = Color(0xFF6B7280), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 22.dp))
            SettingsPrivacySection("1. Welcome to Zyora", "This User Agreement (\u0022Agreement\u0022) governs your access to and use of Zyora Group Voice Chat (\u0022Zyora\u0022, \u0022we\u0022, \u0022our\u0022, or \u0022us\u0022), a social entertainment application where adults can create profiles, discover and join group voice rooms, communicate, make friends, share content, and use supported interactive features. By registering, accessing, or using Zyora, you agree to this Agreement and our Privacy Policy. If you do not agree, do not use the service.")
            SettingsPrivacySection("2. Eligibility and Age Requirement", "Zyora is intended only for people aged 18 or older. You must be at least 18 years old to create an account or use any feature. By using Zyora, you confirm that you meet this requirement and have the legal capacity to accept this Agreement. Do not create an account on behalf of a person under 18.")
            SettingsPrivacySection("3. Your Account and Security", "You are responsible for providing accurate account information, keeping your login credentials secure, and all activity carried out through your account. Do not impersonate another person, sell or share access to your account, or create accounts to evade restrictions. Tell us promptly through in-app support if you believe your account has been accessed without permission. We may ask for information reasonably needed to verify account ownership.")
            SettingsPrivacySection("4. Profiles and Social Features", "You may create and update a profile, follow or interact with other users, discover people, and participate in communities. You are responsible for the information and content you choose to make public. Other users may be able to view your public nickname, profile picture, account identifier, and other profile details according to the app's features and settings. Do not post another person's private information without permission.")
            SettingsPrivacySection("5. Voice Rooms, Messages and User Content", "Zyora provides group voice rooms, text messaging, room participation, and other social communication features. You are responsible for what you say, send, upload, stream, or otherwise make available (\u0022User Content\u0022). You must have the rights and permissions needed to share User Content. Do not use the service to threaten, harass, bully, exploit, defraud, sexually exploit, or unlawfully target anyone; share illegal, abusive, hateful, or deceptive content; violate another person's privacy or intellectual-property rights; or disrupt rooms and conversations.")
            SettingsPrivacySection("6. Community Rules and Safety", "Treat other users respectfully. Do not engage in harassment, hate speech, threats, stalking, scams, spam, manipulation, unauthorized promotion, account trading, or attempts to interfere with the app or its users. Do not misuse reporting, moderation, room-host, or administrative features. Use the in-app report or support options to raise safety concerns. We may review reported activity and take action to protect the community.")
            SettingsPrivacySection("7. Virtual Coins, Diamonds and Gifts", "Coins, diamonds, gifts, levels, badges, frames, and similar items are virtual features for use within Zyora. They are not bank deposits, legal tender, securities, or real-world money. Unless a feature expressly states otherwise in writing, virtual items have no cash value, cannot be withdrawn or redeemed for money, cannot be transferred outside Zyora, and may not be sold or exchanged privately. Virtual gifts are intended for in-app social entertainment. Displayed balances and item availability are subject to the app's records and applicable purchase rules.")
            SettingsPrivacySection("8. Purchases, Payments and Refunds", "Where purchases are offered, payments are processed through the payment provider presented at checkout, such as Google Play. Prices, taxes, payment terms, cancellations, and refund eligibility are governed by the checkout information and the applicable payment provider's rules and applicable law. Do not make unauthorized or fraudulent payment claims or attempt chargeback abuse. Contact the payment provider for store-billed purchase questions and Zyora support for in-app delivery issues.")
            SettingsPrivacySection("9. Games and Entertainment Features", "Any games, rankings, events, rewards, or interactive entertainment features made available in Zyora are provided for in-app entertainment and are subject to their displayed rules. Do not exploit bugs, manipulate results, use bots or unauthorized tools, or interfere with fair operation. Zyora does not offer real-money gambling or betting, and virtual items must not be treated as a promise of financial return.")
            SettingsPrivacySection("10. Intellectual Property and Permission to Use Content", "Zyora and its software, design, branding, graphics, and service materials are owned by or licensed to us and are protected by applicable intellectual-property laws. We grant you a limited, personal, non-exclusive, revocable, non-transferable permission to use the app for its intended purposes while you comply with this Agreement. You retain rights you hold in your User Content. You allow us to host, store, display, transmit, and process that content as reasonably necessary to operate, secure, and provide the features you choose to use.")
            SettingsPrivacySection("11. Prohibited Technical Activity", "You must not reverse engineer, decompile, modify, or interfere with Zyora except where applicable law permits; bypass security or access controls; scrape or harvest user information; introduce malware; overload or disrupt servers; use automated access without permission; or exploit vulnerabilities. You must not use Zyora for unlawful purposes.")
            SettingsPrivacySection("12. Moderation, Suspension and Account Closure", "To protect users and the service, we may remove or restrict content, limit feature access, suspend room privileges, or suspend or terminate accounts when we reasonably believe this Agreement, community rules, or applicable law has been violated, or where action is needed for safety, security, or service integrity. Where appropriate, you may contact support to ask about an action. You may stop using Zyora at any time and request account deletion through the in-app account-deletion feature, subject to the process and applicable legal retention requirements.")
            SettingsPrivacySection("13. Service Changes and Availability", "We may add, change, pause, or discontinue features to maintain or improve Zyora, address security issues, or meet legal requirements. We aim to keep the service available and reliable, but uninterrupted or error-free operation cannot be guaranteed. Features may depend on your device, network connection, permissions, and third-party services.")
            SettingsPrivacySection("14. Privacy and Personal Information", "Our Privacy Policy explains what information Zyora processes, why it is used, how it may be shared, and the choices available to you. By using Zyora, you acknowledge that your information will be handled as described in that policy. Please review the Privacy Policy from Settings before using the service.")
            SettingsPrivacySection("15. Disclaimers and Limitation", "Zyora is provided on an \u0022as available\u0022 basis to the extent permitted by law. We do not guarantee that user statements, profiles, content, or interactions are accurate, safe, or suitable. You are responsible for your interactions with other users and should use caution when sharing information or communicating with people you do not know. Nothing in this Agreement excludes rights or remedies that cannot legally be excluded. To the extent permitted by applicable law, we are not responsible for indirect or consequential losses arising from use of the service.")
            SettingsPrivacySection("16. Updates to This Agreement", "We may update this Agreement when Zyora's features, operations, or legal requirements change. The updated version will be made available in the app with a revised Last Updated date. Your continued use after an updated Agreement becomes effective means you accept the revised terms, to the extent permitted by applicable law. If you do not agree, stop using Zyora.")
            SettingsPrivacySection("17. Applicable Law and Contact", "This Agreement is subject to applicable laws. Any mandatory consumer or other legal rights available to you remain unaffected. For questions, complaints, or support relating to this Agreement, contact zyoralive90@gmail.com. Application: Zyora Group Voice Chat. Minimum age: 18+.")
            Spacer(Modifier.height(30.dp))
        }
        return
    }

    // Delete Account Page Logic
    if (showDeleteAccount) {
        Box(
            Modifier
                .fillMaxSize()
                // Pura grey karr diya, blue gradient hata diya
                .background(PageBackgroundGrey)
        ) {
            Column(Modifier.fillMaxSize()) {
                SettingsSubHeader("Delete Account") { showDeleteAccount = false }
                
                // White Info Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .padding(24.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Warning Icon
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(DeleteOrangeIcon, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("!", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        
                        Spacer(modifier = Modifier.height(16.dp))
                        
                        Text(
                            text = "Are you sure you want to\ndelete this account (" + (settingsContext.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE).getString("name", "User") ?: "User") + " ID: " + (settingsContext.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE).getString("accountId", null)?.takeIf { it.isNotBlank() } ?: settingsContext.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE).getString("uid", "").orEmpty()) + ")?",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                            textAlign = TextAlign.Center,
                            lineHeight = 26.sp
                        )
                        
                        Spacer(modifier = Modifier.height(24.dp))
                        
                        // List items
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            DeleteAccountListItem("1. All account-related information, including friends, followers, and chat records, will be permanently deleted.")
                            DeleteAccountListItem("2. Your rank, account balance, and all personal data will be cleared.")
                            DeleteAccountListItem("3. Once deleted, the account cannot be recovered, and you will no longer be able to log in.")
                            DeleteAccountListItem("4. The account deletion process takes 7 days, during which you can request recovery.")
                        }
                    }
                }
            }
            
            // Bottom Action Buttons
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Cancel Button
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .clickable { showDeleteAccount = false },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Cancel", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color(0xFF6B7280))
                }
                
                // Delete Button (Opens Dialog)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .background(LogoutRed, RoundedCornerShape(8.dp))
                        .clickable { showDeleteConfirmDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Delete", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
                }
            }
        }
        return
    }

    // About Page Logic
    if (showAbout) {
        Column(Modifier.fillMaxSize().background(Color.White)) {
            SettingsSubHeader("About Us") { showAbout = false }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp)
            ) {
                Text(
                    "About Us",
                    modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.Black,
                    textAlign = TextAlign.Center,
                    letterSpacing = (-0.4).sp
                )
                Text(
                    "Welcome to Zyora — a place to connect, make friends, and share good moments. Join lively voice rooms, meet people with similar interests, chat together, express yourself, and enjoy a welcoming social community wherever you are.",
                    fontSize = 15.sp, lineHeight = 25.sp, color = Color(0xFF333333), letterSpacing = 0.2.sp
                )
                Spacer(Modifier.height(24.dp))
                Text("Discover what you can enjoy on Zyora:", fontSize = 15.sp, lineHeight = 25.sp, color = Color(0xFF333333))
                Spacer(Modifier.height(12.dp))
                Text("• Voice Chat", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF333333))
                Text("Join voice rooms, talk with friends in real time, and enjoy conversations with people from different places.", fontSize = 15.sp, lineHeight = 25.sp, color = Color(0xFF333333))
                Spacer(Modifier.height(16.dp))
                Text("• Rooms & Community", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF333333))
                Text("Explore rooms for different interests, join group conversations, and be part of shared moments and online parties.", fontSize = 15.sp, lineHeight = 25.sp, color = Color(0xFF333333))
                Spacer(Modifier.height(16.dp))
                Text("• Gifts & Expression", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF333333))
                Text("Send virtual gifts, celebrate your friends, and make your time together more memorable.", fontSize = 15.sp, lineHeight = 25.sp, color = Color(0xFF333333))
            }
        }
        return
    }

    // Main Settings Page
    Column(Modifier.fillMaxSize().background(PageBackgroundGrey)) { 
        
        // Top Section
        Column(Modifier.fillMaxWidth().background(Color.White)) {
            // Header
            Row(
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clickable { onBack() }.padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                        val stroke = 2.4.dp.toPx()
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.86f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.20f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.80f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
                Text(
                    text = "Setting",
                    modifier = Modifier.weight(1f),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsInk,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.width(40.dp))
            }

            SettingsDividerLine()
            
            // Options - Underscores removed, direct string used
            SettingsNavigationRow("Privacy Policy") { showPrivacyPolicy = true }
            SettingsDividerLine()
            SettingsNavigationRow("User Agreement") { showUserAgreement = true }
            SettingsDividerLine()
            SettingsNavigationRow("About Us") { showAbout = true }
            SettingsDividerLine()
            SettingsNavigationRow("Delete Account") { showDeleteAccount = true }
        }

        Spacer(Modifier.height(16.dp))

        // Logout Section
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color.White)
                .clickable { showLogoutConfirmDialog = true }
                .padding(vertical = 18.dp), 
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Log Out", 
                fontSize = 16.sp, 
                fontWeight = FontWeight.Medium, 
                color = LogoutRed 
            )
        }
    }
}

@Composable
private fun SettingsPrivacySection(title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Text(title, color = Color(0xFF111827), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Color(0xFF374151), fontSize = 14.sp, lineHeight = 22.sp)
    }
}

@Composable
private fun DeleteAccountListItem(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        color = Color(0xFF4B5563),
        lineHeight = 20.sp,
        textAlign = TextAlign.Start,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SettingsSubHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(32.dp).clickable { onBack() }, contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                val stroke = 2.4.dp.toPx()
                drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.86f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.20f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(SettingsInk, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.80f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = SettingsInk)
        }
        Spacer(Modifier.width(32.dp))
    }
}

@Composable
private fun SettingsNavigationRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), fontSize = 16.sp, color = SettingsBody)
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            val stroke = 1.8.dp.toPx()
            drawLine(SettingsMuted, androidx.compose.ui.geometry.Offset(size.width * 0.38f, size.height * 0.2f), androidx.compose.ui.geometry.Offset(size.width * 0.68f, size.height * 0.5f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(SettingsMuted, androidx.compose.ui.geometry.Offset(size.width * 0.68f, size.height * 0.5f), androidx.compose.ui.geometry.Offset(size.width * 0.38f, size.height * 0.8f), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

@Composable
private fun SettingsDividerLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(SettingsDivider))
}
