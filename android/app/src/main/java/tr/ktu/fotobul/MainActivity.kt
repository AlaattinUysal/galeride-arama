package tr.ktu.fotobul

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import tr.ktu.fotobul.ui.detail.PhotoDetailScreen
import tr.ktu.fotobul.ui.personal.NewPersonalConceptScreen
import tr.ktu.fotobul.ui.personal.PersonalConceptsScreen
import tr.ktu.fotobul.ui.search.SearchScreen
import tr.ktu.fotobul.ui.theme.FotoBulTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FotoBulTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "arama") {
                    composable("arama") {
                        SearchScreen(
                            onOpenPhoto = { id -> nav.navigate("foto/$id") },
                            onOpenPersonal = { nav.navigate("kavramlar") },
                        )
                    }
                    composable("foto/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                        PhotoDetailScreen(photoId = e.arguments!!.getLong("id"), onBack = { nav.popBackStack() })
                    }
                    composable("kavramlar") {
                        PersonalConceptsScreen(onBack = { nav.popBackStack() }, onNew = { nav.navigate("kavram-ekle") })
                    }
                    composable("kavram-ekle") {
                        NewPersonalConceptScreen(onDone = { nav.popBackStack() })
                    }
                }
            }
        }
    }
}
