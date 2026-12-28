package rocks.pkb.plektra.commands

import android.content.Context
import rocks.pkb.plektra.AppListHelper
import rocks.pkb.plektra.InstalledApp

class AppCommandSource : CommandSource {
    override val id = CommandSourceId.Apps

    override fun getCommands(context: Context) = load(context, { true }, {})

    internal fun load(context: Context, active: () -> Boolean, incomplete: () -> Unit) =
        AppListHelper.getInstalledApps(context, active, incomplete).map(::target)

    internal fun resolve(context: Context, commandId: String): CommandTarget? {
        if (!commandId.startsWith("app:")) return null
        val name = commandId.removePrefix("app:")
        if (!AppListHelper.isLaunchable(context, name)) return null
        return AppListHelper.lookup(context, name)?.let(::target)
    }

    private fun target(app: InstalledApp) =
        CommandTarget(
            id = "app:${app.packageName}",
            source = id,
            kind = CommandKind.App,
            label = app.appName,
            subtitle = app.packageName,
            icon = CommandIcon.DrawableIcon(app.icon),
            launch = CommandLaunchSpec.AppPackage(app.packageName),
            capabilities = setOf(
                CommandCapability.LaunchesActivity,
                CommandCapability.RequiresInstalledPackage
            ),
            defaultSurfaces = setOf(CommandSurface.AssignedKey, CommandSurface.QuickLauncher, CommandSurface.NavMode),
            searchTokens = listOf(app.appName, app.packageName)
        )
}
