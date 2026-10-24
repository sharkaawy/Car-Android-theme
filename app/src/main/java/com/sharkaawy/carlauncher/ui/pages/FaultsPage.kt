package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.obd.DtcInfo
import com.sharkaawy.carlauncher.obd.FaultReport
import com.sharkaawy.carlauncher.obd.FaultsState
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import java.util.Locale

@Composable
fun FaultsPage(vm: CarCore) {
    val state by vm.faults.collectAsStateWithLifecycle()
    val obdStatus by vm.obdStatus.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val busy = state == FaultsState.Busy

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassChip(true, { if (!busy) { confirmClear = false; vm.readFaults() } }) {
                Text(
                    stringResource(R.string.faults_read), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                )
            }
            GlassChip(false, {
                if (busy) return@GlassChip
                if (confirmClear) { confirmClear = false; vm.clearFaults() } else confirmClear = true
            }) {
                Text(
                    stringResource(if (confirmClear) R.string.faults_clear_confirm else R.string.faults_clear),
                    fontSize = 18.sp, color = if (confirmClear) Danger else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                )
            }
        }
        if (obdStatus != ObdStatus.Connected) {
            Text(stringResource(R.string.faults_not_connected), color = Warn, fontSize = 16.sp)
        }

        when (val s = state) {
            FaultsState.Idle -> Text(stringResource(R.string.faults_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
            FaultsState.Busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                Text(stringResource(R.string.faults_reading), fontSize = 18.sp)
            }
            is FaultsState.Failed -> Text(s.message, color = Danger, fontSize = 16.sp)
            is FaultsState.Report -> ReportView(s.report, s.justCleared, Modifier.weight(1f))
        }

        Text(stringResource(R.string.faults_disclaimer), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable
private fun ReportView(report: FaultReport, justCleared: Boolean, modifier: Modifier) {
    val arabic = Locale.getDefault().language == "ar"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        report.mil?.let { mil ->
            Text(
                stringResource(if (mil.on) R.string.faults_mil_on else R.string.faults_mil_off) +
                    "  •  " + stringResource(R.string.faults_count, report.codes.size),
                fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (mil.on) Danger else MaterialTheme.colorScheme.primary,
            )
        }
        if (justCleared) Text(stringResource(R.string.faults_cleared), color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
        if (report.codes.isEmpty()) {
            Text(stringResource(R.string.faults_none), fontSize = 20.sp)
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(report.codes, key = { it }) { code ->
                    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            Text(code, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(
                                DtcInfo.describe(code, arabic)
                                    ?: stringResource(
                                        if (DtcInfo.isManufacturerSpecific(code)) R.string.faults_maker_code else R.string.faults_unknown_code
                                    ),
                                fontSize = 18.sp, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
