package com.gmp.offline.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gmp.offline.data.repository.AuthRepository
import com.gmp.offline.ui.HomeScreen
import com.gmp.offline.ui.admin.AdminHomeScreen
import com.gmp.offline.ui.admin.CatalogScreen
import com.gmp.offline.ui.admin.GalleryScreen
import com.gmp.offline.ui.admin.StoreScreen
import com.gmp.offline.ui.calculators.CalculatorPlaceholderScreen
import com.gmp.offline.ui.comercial.ComercialJobsListScreen
import com.gmp.offline.ui.comercial.JobDetailScreen
import com.gmp.offline.ui.comercial.JobFormScreen
import com.gmp.offline.ui.login.LoginScreen
import com.gmp.offline.ui.mppt.MpptCalculatorScreen
import com.gmp.offline.ui.notes.NoteEditorScreen
import com.gmp.offline.ui.notes.NotesListScreen
import com.gmp.offline.ui.quotes.QuoteEditorScreen
import com.gmp.offline.ui.quotes.QuoteTemplateEditorScreen
import com.gmp.offline.ui.quotes.QuoteTemplatesListScreen
import com.gmp.offline.ui.quotes.QuotesListScreen
import com.gmp.offline.ui.worker.WorkerHomeScreen
import com.gmp.offline.ui.worker.WorkerJobDetailScreen

object GmpRoutes {
    const val LOGIN = "login"; const val HOME = "home"
    const val JOB_FORM = "job_form?jobUuid={jobUuid}"; const val JOB_DETAIL = "job_detail/{jobUuid}"
    const val NOTES = "notes"; const val NOTE_EDITOR = "note_editor?noteUuid={noteUuid}"
    const val CALCULATOR_MPPT = "calculator_mppt"; const val CALCULATOR_CONSUMPTION = "calculator_consumption"
    const val CATALOG = "catalog"
    const val STORE = "store"
    const val GALLERY = "gallery"
    const val QUOTES = "quotes"
    const val QUOTE_EDITOR = "quote_editor?quoteUuid={quoteUuid}"
    const val QUOTE_TEMPLATES = "quote_templates"
    const val QUOTE_TEMPLATE_EDITOR = "quote_template_editor?templateUuid={templateUuid}"
    fun jobForm(jobUuid: String? = null) = if (jobUuid != null) "job_form?jobUuid=$jobUuid" else "job_form"
    fun jobDetail(jobUuid: String) = "job_detail/$jobUuid"
    fun noteEditor(noteUuid: String? = null) = if (noteUuid != null) "note_editor?noteUuid=$noteUuid" else "note_editor"
    fun quoteEditor(quoteUuid: String? = null) = if (quoteUuid != null) "quote_editor?quoteUuid=$quoteUuid" else "quote_editor"
    fun quoteTemplateEditor(templateUuid: String? = null) = if (templateUuid != null) "quote_template_editor?templateUuid=$templateUuid" else "quote_template_editor"
}

@Composable
fun GmpNavGraph(authRepository: AuthRepository, navController: NavHostController = rememberNavController()) {
    val startDestination = if (authRepository.isLoggedIn) GmpRoutes.HOME else GmpRoutes.LOGIN
    val openNotes = { navController.navigate(GmpRoutes.NOTES) }
    val openMppt = { navController.navigate(GmpRoutes.CALCULATOR_MPPT) }
    val openConsumption = { navController.navigate(GmpRoutes.CALCULATOR_CONSUMPTION) }
    val openCatalog = { navController.navigate(GmpRoutes.CATALOG) }
    val openStore = { navController.navigate(GmpRoutes.STORE) }
    val openGallery = { navController.navigate(GmpRoutes.GALLERY) }
    val openQuotes = { navController.navigate(GmpRoutes.QUOTES) }
    val logout = { navController.navigate(GmpRoutes.LOGIN) { popUpTo(GmpRoutes.HOME) { inclusive = true } } }

    // Si el servidor rechaza el token (401), volver al login sin borrar los
    // datos locales: al entrar de nuevo con el mismo usuario se reenvía lo
    // que haya quedado pendiente en el outbox.
    val sessionExpired by authRepository.sessionExpired.collectAsState()
    LaunchedEffect(sessionExpired) {
        if (sessionExpired && navController.currentDestination?.route != GmpRoutes.LOGIN) {
            navController.navigate(GmpRoutes.LOGIN) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(GmpRoutes.LOGIN) {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(GmpRoutes.HOME) {
                        popUpTo(GmpRoutes.LOGIN) { inclusive = true }
                    }
                },
            )
        }

        composable(GmpRoutes.HOME) {
            when (authRepository.currentRole) {
                "comercial" -> ComercialJobsListScreen(
                    onLoggedOut = logout,
                    onCreateJob = { navController.navigate(GmpRoutes.jobForm()) },
                    onOpenJob = { navController.navigate(GmpRoutes.jobDetail(it)) },
                    onOpenNotes = openNotes,
                    onOpenMpptCalculator = openMppt,
                    onOpenConsumptionCalculator = openConsumption,
                    onOpenCatalog = openCatalog,
                    onOpenStore = openStore,
                    onOpenGallery = openGallery,
                    onOpenQuotes = openQuotes,
                )
                "admin" -> AdminHomeScreen(
                    onLoggedOut = logout,
                    onCreateJob = { navController.navigate(GmpRoutes.jobForm()) },
                    onOpenJob = { navController.navigate(GmpRoutes.jobDetail(it)) },
                    onOpenNotes = openNotes,
                    onOpenMpptCalculator = openMppt,
                    onOpenConsumptionCalculator = openConsumption,
                    onOpenCatalog = openCatalog,
                    onOpenStore = openStore,
                    onOpenGallery = openGallery,
                    onOpenQuotes = openQuotes,
                )
                "trabajador" -> WorkerHomeScreen(
                    onLoggedOut = logout,
                    onOpenJob = { navController.navigate(GmpRoutes.jobDetail(it)) },
                    onOpenNotes = openNotes,
                    onOpenMpptCalculator = openMppt,
                    onOpenConsumptionCalculator = openConsumption,
                )
                else -> HomeScreen(onLoggedOut = logout)
            }
        }

        composable(
            route = GmpRoutes.JOB_FORM,
            arguments = listOf(navArgument("jobUuid") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }),
        ) {
            JobFormScreen(
                onBack = { navController.popBackStack() },
                onSaved = { uuid ->
                    navController.navigate(GmpRoutes.jobDetail(uuid)) {
                        popUpTo(GmpRoutes.JOB_FORM) { inclusive = true }
                    }
                },
            )
        }

        composable(
            route = GmpRoutes.JOB_DETAIL,
            arguments = listOf(navArgument("jobUuid") { type = NavType.StringType }),
        ) {
            if (authRepository.currentRole == "trabajador") {
                WorkerJobDetailScreen(onBack = { navController.popBackStack() })
            } else {
                JobDetailScreen(
                    onBack = { navController.popBackStack() },
                    onEditJob = { navController.navigate(GmpRoutes.jobForm(it)) },
                )
            }
        }

        composable(GmpRoutes.NOTES) {
            NotesListScreen(
                onBack = { navController.popBackStack() },
                onCreate = { navController.navigate(GmpRoutes.noteEditor()) },
                onOpen = { navController.navigate(GmpRoutes.noteEditor(it)) },
            )
        }

        composable(
            route = GmpRoutes.NOTE_EDITOR,
            arguments = listOf(navArgument("noteUuid") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }),
        ) { entry ->
            NoteEditorScreen(
                noteUuid = entry.arguments?.getString("noteUuid"),
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
            )
        }

        composable(GmpRoutes.QUOTES) {
            QuotesListScreen(
                onBack = { navController.popBackStack() },
                onCreate = { navController.navigate(GmpRoutes.quoteEditor()) },
                onOpen = { navController.navigate(GmpRoutes.quoteEditor(it)) },
                onOpenTemplates = { navController.navigate(GmpRoutes.QUOTE_TEMPLATES) },
            )
        }

        composable(
            route = GmpRoutes.QUOTE_EDITOR,
            arguments = listOf(navArgument("quoteUuid") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }),
        ) {
            QuoteEditorScreen(onBack = { navController.popBackStack() })
        }

        composable(GmpRoutes.QUOTE_TEMPLATES) {
            QuoteTemplatesListScreen(
                onBack = { navController.popBackStack() },
                onCreate = { navController.navigate(GmpRoutes.quoteTemplateEditor()) },
                onOpen = { navController.navigate(GmpRoutes.quoteTemplateEditor(it)) },
            )
        }

        composable(
            route = GmpRoutes.QUOTE_TEMPLATE_EDITOR,
            arguments = listOf(navArgument("templateUuid") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }),
        ) {
            QuoteTemplateEditorScreen(onBack = { navController.popBackStack() })
        }

        composable(GmpRoutes.CATALOG) {
            CatalogScreen(onBack = { navController.popBackStack() })
        }
        composable(GmpRoutes.STORE) {
            StoreScreen(onBack = { navController.popBackStack() })
        }
        composable(GmpRoutes.GALLERY) {
            GalleryScreen(onBack = { navController.popBackStack() })
        }

        composable(GmpRoutes.CALCULATOR_MPPT) {
            MpptCalculatorScreen(onBack = { navController.popBackStack() })
        }

        composable(GmpRoutes.CALCULATOR_CONSUMPTION) {
            CalculatorPlaceholderScreen(
                title = "Calculadora de Consumo",
                onBack = { navController.popBackStack() },
            )
        }
    }
}
