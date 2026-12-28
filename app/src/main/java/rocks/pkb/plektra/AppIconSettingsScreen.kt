package rocks.pkb.plektra

import android.widget.ImageView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

// The mipmap is adaptive XML on supported devices. Use the platform drawable loader.
@Composable
internal fun ChagulLogo(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            ImageView(context).apply {
                setImageResource(R.mipmap.ic_chagul)
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppIconSettingsScreen(modifier: Modifier = Modifier, onBack: () -> Unit) {
    Scaffold(topBar = {
        PlektraSettingsHeader(stringResource(R.string.app_icon_title), onBack)
    }) { padding ->
        Column(
            modifier = modifier.fillMaxWidth().padding(padding).padding(20.dp)
                .settingRow(SettingLinkIds.CUSTOMIZATION_APP_ICON),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ChagulLogo(Modifier.size(112.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
        }
    }
}
