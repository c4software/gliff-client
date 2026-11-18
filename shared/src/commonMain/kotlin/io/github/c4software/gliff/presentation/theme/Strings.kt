package io.github.c4software.gliff.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.intl.Locale
import io.github.c4software.gliff.domain.session.SessionError
import io.github.c4software.gliff.domain.tunnel.Route
import io.github.c4software.gliff.domain.tunnel.TunnelLoginException

/** Every text the screens show. */
interface Strings {
    val appName: String get() = "gliff"
    val sshKey: String
    val addMachine: String
    val editMachine: String
    val noMachines: String
    val firstSteps: String
    val privateScreen: String
    val mirror: String
    fun mirrorOf(output: String): String
    val hostKeyNotSeen: String
    val edit: String
    val delete: String
    val clone: String
    val cloneMachine: String
    val closeTab: String
    val openAnother: String
    val sessionOpen: String
    val cancel: String
    val save: String
    val close: String
    val copy: String
    val copied: String
    val address: String
    val addressHint: String
    val addressError: String
    val outputName: String
    val outputHint: String
    val serverPath: String
    val keyTitle: String
    val keyExplain: String
    val keyLoading: String
    fun connecting(address: String, tunnel: String?): String

    /** How a session through a Tunnel reaches its machine. */
    fun route(route: Route): String
    val hostKeyTitle: String
    fun hostKeyExplain(address: String): String
    val hostKeyChangedTitle: String
    fun hostKeyChangedExplain(address: String): String
    val previousKey: String
    val trust: String
    val trustNewKey: String
    val failedTitle: String
    val incompatibleTitle: String
    val machineRemoved: String
    val serverClosed: String
    val retry: String
    val logIn: String
    fun tunnelNeedsLogin(tunnel: String): String
    fun tunnelNameNotFound(tunnel: String, host: String): String
    fun tunnelPeerUnreachable(tunnel: String, host: String, detail: String): String
    val tunnelRemoved: String
    val back: String
    val sessionEnded: String
    val options: String
    val scaleAuto: String
    val resolutionTitle: String
    val resolutionInherit: String
    val resolutionCustom: String
    val width: String
    val height: String
    val resolutionExplain: String
    val directTouch: String
    val directTouchExplain: String
    val httpMirror: String
    val httpMirrorExplain: String
    val httpMirrorNoNetwork: String
    val mirrorControl: String
    val mirrorControlExplain: String
    val mirrorDark: String
    val mirrorDarkExplain: String
    val keepAwake: String
    val clipboard: String
    val clipboardExplain: String
    val keepAwakeExplain: String
    val desktopFullScreen: String
    val desktopFullScreenExplain: String
    val tailscale: String
    val tunnelsExplain: String
    val noTunnels: String
    val addTunnel: String
    val editTunnel: String
    val tunnelName: String
    val controlServer: String
    val controlServerDefault: String
    val deviceName: String
    val deviceNameLocked: String
    val reachedThrough: String
    val directRoute: String
    val newTunnelOption: String
    fun deleteTunnelTitle(name: String): String
    val deleteTunnelUnused: String
    fun deleteTunnelUsed(machines: String): String
    val loginLoggedIn: String
    val loginNeedsLogin: String
    val loginExpired: String
    val loginLoggedOut: String
    val loginWithKey: String
    val loginInBrowser: String
    val logoutAction: String
    fun logoutTitle(tunnel: String): String
    val logoutExplain: String
    val loginFailedEmptyKey: String
    val loginFailedIncomplete: String
    val loginFailedNodeStopped: String
    val authKey: String
    val loggingIn: String
    fun loginWithKeyTitle(tunnel: String): String
    fun loginFailedTitle(tunnel: String): String
}

object English : Strings {
    override val sshKey = "SSH key"
    override val addMachine = "Add machine"
    override val editMachine = "Edit machine"
    override val noMachines = "No machine yet"
    override val firstSteps =
        "1. Copy this device's SSH key into ~/.ssh/authorized_keys on the remote machine.\n" +
            "2. Add the machine as user@host.\n" +
            "The remote needs gliff-server and a running Hyprland session."
    override val privateScreen = "Private screen"
    override val mirror = "Mirror"
    override fun mirrorOf(output: String) = "Mirror of $output"
    override val hostKeyNotSeen = "host key not seen yet"
    override val edit = "Edit"
    override val delete = "Delete"
    override val clone = "Clone"
    override val cloneMachine = "Clone machine"
    override val closeTab = "Close the session"
    override val openAnother = "Open another machine"
    override val sessionOpen = "Session open"
    override val cancel = "Cancel"
    override val save = "Save"
    override val close = "Close"
    override val copy = "Copy"
    override val copied = "Copied"
    override val address = "Address"
    override val addressHint = "user@host or user@host:port"
    override val addressError = "Expected user@host, optionally :port"
    override val outputName = "Output to mirror"
    override val outputHint = "e.g. DP-1; empty for the focused one"
    override val serverPath = "gliff-server path on the remote"
    override val keyTitle = "This device's SSH key"
    override val keyExplain = "Append this line to ~/.ssh/authorized_keys on each remote machine."
    override val keyLoading = "Creating the key…"
    override fun connecting(address: String, tunnel: String?) =
        if (tunnel == null) "Connecting to $address…" else "Connecting to $address through $tunnel…"
    override fun route(route: Route) = when (route) {
        Route.PeerToPeer -> "Peer-to-peer"
        Route.Relayed -> "Relayed"
        Route.Unknown -> "Finding the route…"
    }
    override val hostKeyTitle = "Unknown machine"
    override fun hostKeyExplain(address: String) =
        "First connection to $address. Check that this fingerprint is the machine's own " +
            "(ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub) before trusting it."
    override val hostKeyChangedTitle = "The machine's key changed"
    override fun hostKeyChangedExplain(address: String) =
        "$address shows another key than the one you trusted. The machine may have been " +
            "reinstalled, or someone is intercepting the connection. Trust the new key only if you know why it changed."
    override val previousKey = "Trusted until now"
    override val trust = "Trust"
    override val trustNewKey = "Trust the new key"
    override val failedTitle = "Connection lost"
    override val incompatibleTitle = "Incompatible versions"
    override val machineRemoved = "This machine was removed."
    override val serverClosed = "The server closed the connection."
    override val retry = "Retry"
    override val logIn = "Log in"
    override fun tunnelNeedsLogin(tunnel: String) = "$tunnel is logged out of Tailscale. Log in to connect through it."
    override fun tunnelNameNotFound(tunnel: String, host: String) =
        "The tailnet of $tunnel has no machine named \"$host\". Check the name in the Tailscale admin console."
    override fun tunnelPeerUnreachable(tunnel: String, host: String, detail: String) =
        "$host did not answer on the tailnet of $tunnel. It may be off or offline.\n$detail"
    override val tunnelRemoved = "The tunnel of this machine was deleted. Edit the machine to choose another, or to connect directly."
    override val back = "Back"
    override val sessionEnded = "Session ended"
    override val options = "Options"
    override val scaleAuto = "Auto"
    override val resolutionTitle = "Resolution"
    override val resolutionInherit = "As in options"
    override val resolutionCustom = "Custom"
    override val width = "Width"
    override val height = "Height"
    override val resolutionExplain =
        "Auto follows the window. A fixed resolution larger than the screen shows more, fitted in it."
    override val directTouch = "Tap where you click"
    override val directTouchExplain = "Off: the screen works as a trackpad. A button in the session switches at any time."
    override val httpMirror = "Web mirror"
    override val httpMirrorExplain =
        "Shows the open session in a web browser on the same network, sized for the browser's window: " +
            "zoom the page out to see more. Anyone who has this address sees your screen: keep it to yourself."
    override val httpMirrorNoNetwork = "No network address yet."
    override val clipboard = "Shared clipboard"
    override val clipboardExplain = "Text copied here can be pasted on the remote, and text copied there lands on this device's clipboard."
    override val keepAwake = "Keep the screen on"
    override val keepAwakeExplain = "The device does not go to sleep while a session is on screen."
    override val desktopFullScreen = "Full screen on a desktop"
    override val desktopFullScreenExplain = "A machine opened from a desktop window takes the whole display. Its header gives the window back."
    override val tailscale = "Tailscale"
    override val tunnelsExplain =
        "A tunnel is a Tailscale login the app holds itself: the phone never joins a tailnet."
    override val noTunnels = "No tunnel yet"
    override val addTunnel = "Add tunnel"
    override val editTunnel = "Edit tunnel"
    override val tunnelName = "Name"
    override val controlServer = "Control server"
    override val controlServerDefault = "tailscale.com"
    override val deviceName = "Device name"
    override val deviceNameLocked = "Fixed since the first login."
    override val reachedThrough = "Reached through"
    override val directRoute = "Direct"
    override val newTunnelOption = "New tunnel…"
    override fun deleteTunnelTitle(name: String) = "Delete $name?"
    override val deleteTunnelUnused = "Its Tailscale login on this device is removed."
    override fun deleteTunnelUsed(machines: String) =
        "These machines will connect directly instead, and you will be asked to trust their host key again: $machines. " +
            "The tunnel's Tailscale login on this device is removed."
    override val loginLoggedIn = "Logged in"
    override val loginNeedsLogin = "Needs login"
    override val loginExpired = "Key expired"
    override val loginLoggedOut = "Logged out"
    override val loginWithKey = "Log in with an auth key"
    override val loginInBrowser = "Log in with the browser"
    override val logoutAction = "Log out"
    override fun logoutTitle(tunnel: String) = "Log out $tunnel?"
    override val logoutExplain = "This device leaves the tailnet. The tunnel then needs a new login."
    override val loginFailedEmptyKey = "The auth key is empty."
    override val loginFailedIncomplete = "Tailscale did not accept the login. The key may be wrong, used up or expired."
    override val loginFailedNodeStopped = "The connection to Tailscale was stopped before the login ended. Try again."
    override val authKey = "Auth key"
    override val loggingIn = "Logging in…"
    override fun loginWithKeyTitle(tunnel: String) = "Log in $tunnel"
    override fun loginFailedTitle(tunnel: String) = "Login to $tunnel failed"
    override val mirrorControl = "Control from the browser"
    override val mirrorControlExplain = "The page's mouse and keyboard drive the session. The address then gives control, not just a view."
    override val mirrorDark = "Dark screen while mirrored"
    override val mirrorDarkExplain = "This device's screen goes black while a browser watches. A touch brings it back for a moment."
}

object French : Strings {
    override val sshKey = "Clé SSH"
    override val addMachine = "Ajouter une machine"
    override val editMachine = "Modifier la machine"
    override val noMachines = "Aucune machine"
    override val firstSteps =
        "1. Copiez la clé SSH de cet appareil dans ~/.ssh/authorized_keys sur la machine distante.\n" +
            "2. Ajoutez la machine sous la forme user@host.\n" +
            "La machine distante doit avoir gliff-server et une session Hyprland ouverte."
    override val privateScreen = "Écran privé"
    override val mirror = "Miroir"
    override fun mirrorOf(output: String) = "Miroir de $output"
    override val hostKeyNotSeen = "clé d'hôte pas encore vue"
    override val edit = "Modifier"
    override val delete = "Supprimer"
    override val clone = "Cloner"
    override val cloneMachine = "Cloner la machine"
    override val closeTab = "Fermer la session"
    override val openAnother = "Ouvrir une autre machine"
    override val sessionOpen = "Session ouverte"
    override val cancel = "Annuler"
    override val save = "Enregistrer"
    override val close = "Fermer"
    override val copy = "Copier"
    override val copied = "Copié"
    override val address = "Adresse"
    override val addressHint = "user@host ou user@host:port"
    override val addressError = "Attendu : user@host, avec :port en option"
    override val outputName = "Sortie à refléter"
    override val outputHint = "ex. DP-1 ; vide pour celle qui a le focus"
    override val serverPath = "Chemin de gliff-server sur la machine"
    override val keyTitle = "Clé SSH de cet appareil"
    override val keyExplain = "Ajoutez cette ligne à ~/.ssh/authorized_keys sur chaque machine distante."
    override val keyLoading = "Création de la clé…"
    override fun connecting(address: String, tunnel: String?) =
        if (tunnel == null) "Connexion à $address…" else "Connexion à $address par $tunnel…"
    override fun route(route: Route) = when (route) {
        Route.PeerToPeer -> "Pair à pair"
        Route.Relayed -> "Via un relais"
        Route.Unknown -> "Recherche du chemin…"
    }
    override val hostKeyTitle = "Machine inconnue"
    override fun hostKeyExplain(address: String) =
        "Première connexion à $address. Vérifiez que cette empreinte est bien celle de la machine " +
            "(ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub) avant de lui faire confiance."
    override val hostKeyChangedTitle = "La clé de la machine a changé"
    override fun hostKeyChangedExplain(address: String) =
        "$address présente une autre clé que celle que vous aviez acceptée. La machine a peut-être été " +
            "réinstallée, ou quelqu'un intercepte la connexion. N'acceptez la nouvelle clé que si vous savez pourquoi elle a changé."
    override val previousKey = "Acceptée jusqu'ici"
    override val trust = "Faire confiance"
    override val trustNewKey = "Accepter la nouvelle clé"
    override val failedTitle = "Connexion perdue"
    override val incompatibleTitle = "Versions incompatibles"
    override val machineRemoved = "Cette machine a été supprimée."
    override val serverClosed = "Le serveur a fermé la connexion."
    override val retry = "Réessayer"
    override val logIn = "Se connecter"
    override fun tunnelNeedsLogin(tunnel: String) =
        "$tunnel n'est plus connecté à Tailscale. Connectez-le pour passer par lui."
    override fun tunnelNameNotFound(tunnel: String, host: String) =
        "Le tailnet de $tunnel ne connaît aucune machine nommée \"$host\". Vérifiez le nom dans la console d'administration Tailscale."
    override fun tunnelPeerUnreachable(tunnel: String, host: String, detail: String) =
        "$host ne répond pas sur le tailnet de $tunnel. Elle est peut-être éteinte ou hors ligne.\n$detail"
    override val tunnelRemoved = "Le tunnel de cette machine a été supprimé. Modifiez la machine pour en choisir un autre, ou pour vous connecter directement."
    override val back = "Retour"
    override val sessionEnded = "Session terminée"
    override val options = "Options"
    override val scaleAuto = "Auto"
    override val resolutionTitle = "Résolution"
    override val resolutionInherit = "Comme les options"
    override val resolutionCustom = "Autre"
    override val width = "Largeur"
    override val height = "Hauteur"
    override val resolutionExplain =
        "Auto suit la fenêtre. Une résolution fixe plus grande que l'écran en montre plus, ajustée dedans."
    override val directTouch = "Cliquer là où l'on touche"
    override val directTouchExplain = "Désactivé : l'écran sert de pavé tactile. Un bouton de la session permet de changer à tout moment."
    override val httpMirror = "Miroir web"
    override val httpMirrorExplain =
        "Affiche la session ouverte dans un navigateur du même réseau, à la taille de sa fenêtre : " +
            "dézoomez la page pour en voir plus. Quiconque a cette adresse voit votre écran : gardez-la pour vous."
    override val httpMirrorNoNetwork = "Pas encore d'adresse réseau."
    override val clipboard = "Presse-papiers partagé"
    override val clipboardExplain = "Le texte copié ici se colle sur la machine distante, et le texte copié là-bas arrive dans le presse-papiers de cet appareil."
    override val keepAwake = "Désactiver la veille"
    override val keepAwakeExplain = "L'appareil ne se met pas en veille tant qu'une session est à l'écran."
    override val desktopFullScreen = "Plein écran sur un bureau"
    override val desktopFullScreenExplain = "Une machine ouverte depuis une fenêtre de bureau prend tout l'écran. Son en-tête la remet en fenêtre."
    override val tailscale = "Tailscale"
    override val tunnelsExplain =
        "Un tunnel est une connexion Tailscale gérée par l'app : le téléphone ne rejoint aucun tailnet."
    override val noTunnels = "Aucun tunnel"
    override val addTunnel = "Ajouter un tunnel"
    override val editTunnel = "Modifier le tunnel"
    override val tunnelName = "Nom"
    override val controlServer = "Serveur de contrôle"
    override val controlServerDefault = "tailscale.com"
    override val deviceName = "Nom de l'appareil"
    override val deviceNameLocked = "Fixé depuis la première connexion."
    override val reachedThrough = "Joint par"
    override val directRoute = "Direct"
    override val newTunnelOption = "Nouveau tunnel…"
    override fun deleteTunnelTitle(name: String) = "Supprimer $name ?"
    override val deleteTunnelUnused = "Sa connexion Tailscale sur cet appareil est supprimée."
    override fun deleteTunnelUsed(machines: String) =
        "Ces machines se connecteront directement, et la clé de leur hôte sera à approuver de nouveau : $machines. " +
            "La connexion Tailscale du tunnel sur cet appareil est supprimée."
    override val loginLoggedIn = "Connecté"
    override val loginNeedsLogin = "Connexion requise"
    override val loginExpired = "Clé expirée"
    override val loginLoggedOut = "Déconnecté"
    override val loginWithKey = "Se connecter avec une clé d'authentification"
    override val loginInBrowser = "Se connecter avec le navigateur"
    override val logoutAction = "Se déconnecter"
    override fun logoutTitle(tunnel: String) = "Déconnecter $tunnel ?"
    override val logoutExplain = "Cet appareil quitte le tailnet. Le tunnel demandera alors une nouvelle connexion."
    override val loginFailedEmptyKey = "La clé d'authentification est vide."
    override val loginFailedIncomplete = "Tailscale n'a pas accepté la connexion. La clé est peut-être erronée, épuisée ou expirée."
    override val loginFailedNodeStopped = "La connexion à Tailscale s'est arrêtée avant la fin. Réessayez."
    override val authKey = "Clé d'authentification"
    override val loggingIn = "Connexion…"
    override fun loginWithKeyTitle(tunnel: String) = "Connecter $tunnel"
    override fun loginFailedTitle(tunnel: String) = "La connexion de $tunnel a échoué"
    override val mirrorControl = "Contrôle depuis le navigateur"
    override val mirrorControlExplain = "La souris et le clavier de la page pilotent la session. L'adresse donne alors le contrôle, plus seulement la vue."
    override val mirrorDark = "Écran noir pendant le miroir"
    override val mirrorDarkExplain = "L'écran de cet appareil passe au noir tant qu'un navigateur regarde. Un appui le rallume un moment."
}

@Composable
fun rememberStrings(): Strings {
    val language = Locale.current.language
    return remember(language) { if (language == "fr") French else English }
}

/** What to say of a session that stopped; what the other end said is shown as it is. */
fun Strings.failure(error: SessionError): String = when (error) {
    SessionError.MachineRemoved -> machineRemoved
    SessionError.ServerClosed -> serverClosed
    is SessionError.Incompatible -> error.detail
    is SessionError.Connection -> error.detail
    is SessionError.TunnelNeedsLogin -> tunnelNeedsLogin(error.tunnel)
    is SessionError.TunnelNameNotFound -> tunnelNameNotFound(error.tunnel, error.host)
    is SessionError.TunnelPeerUnreachable -> tunnelPeerUnreachable(error.tunnel, error.host, error.detail)
    SessionError.TunnelRemoved -> tunnelRemoved
}

/** What to say of a login that did not work; what the node said follows as it is. */
fun Strings.loginFailure(error: TunnelLoginException): String = when (error) {
    is TunnelLoginException.EmptyAuthKey -> loginFailedEmptyKey
    is TunnelLoginException.NodeStopped -> loginFailedNodeStopped
    is TunnelLoginException.Incomplete -> "$loginFailedIncomplete\n${error.message}"
    is TunnelLoginException.Other -> error.message.orEmpty()
}
