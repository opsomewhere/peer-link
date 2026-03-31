package com.op.offlinechat.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.op.offlinechat.*

@Composable
fun MainAppContainer(
    meshViewModel: MeshViewModel,
    groupViewModel: GroupViewModel = viewModel(),
    onEditProfile: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val selectedPeerId by meshViewModel.selectedPeerId.collectAsState()
    val selectedGroupId by groupViewModel.selectedGroupId.collectAsState()
    
    val showPrivateChat = selectedPeerId != null
    val showGroupChat = selectedGroupId != null
    val isKeyboardVisible = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp

    Scaffold(
        bottomBar = {
            if (!showPrivateChat && !showGroupChat && !isKeyboardVisible) {
                Surface(
                    modifier = Modifier.fillMaxWidth().height(64.dp).shadow(elevation = 8.dp),
                    color = Color.White,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        BottomTabItem(Icons.AutoMirrored.Filled.Chat, "Global", selectedTab == 0, Modifier.weight(1f)) { selectedTab = 0 }
                        BottomTabItem(Icons.Default.Groups, "Groups", selectedTab == 1, Modifier.weight(1f)) { selectedTab = 1 }
                        BottomTabItem(Icons.Default.People, "Peers", selectedTab == 2, Modifier.weight(1f)) { selectedTab = 2 }
                        BottomTabItem(Icons.Default.Person, "Profile", selectedTab == 3, Modifier.weight(1f)) { selectedTab = 3 }
                    }
                }
            }
        },
        containerColor = Color.White
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(if (showPrivateChat || showGroupChat || isKeyboardVisible) PaddingValues(0.dp) else padding)) {
            var innerScreen by remember { mutableStateOf("list") }

            when {
                showPrivateChat -> PrivateChatScreen(meshViewModel)
                showGroupChat -> GroupChatScreen(groupViewModel, meshViewModel, onBack = { groupViewModel.selectGroup(null) })
                selectedTab == 0 -> GlobalChatScreen(meshViewModel, onBack = { /* Tab navigation back action */ })
                selectedTab == 1 -> {
                    Crossfade(targetState = innerScreen) { screen ->
                        when(screen) {
                            "list" -> GroupsScreen(
                                groupViewModel, 
                                meshViewModel, 
                                onGroupClick = { groupViewModel.selectGroup(it) },
                                onCreateGroup = { innerScreen = "create" }
                            )
                            "create" -> CreateGroupScreen(
                                groupViewModel, 
                                meshViewModel, 
                                onBack = { innerScreen = "list" },
                                onCreated = { innerScreen = "list" }
                            )
                        }
                    }
                }
                selectedTab == 2 -> PeersScreen(meshViewModel)
                selectedTab == 3 -> ModernProfileScreen(meshViewModel, onEdit = onEditProfile)
            }
        }
    }
}
