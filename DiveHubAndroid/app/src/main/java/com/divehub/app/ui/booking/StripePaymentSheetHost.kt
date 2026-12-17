package com.divehub.app.ui.booking

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.stripe.android.PaymentConfiguration
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetResult

/**
 * Presents Stripe PaymentSheet when [pending] is set. Calls [onResult] once per present.
 */
@Composable
fun StripePaymentSheetHost(
    pending: PendingStripeConfirm?,
    onPresented: () -> Unit,
    onResult: (PaymentSheetResult) -> Unit,
) {
    val context = LocalContext.current
    val latestOnResult by rememberUpdatedState(onResult)
    val resultBridge = remember {
        object {
            var handler: (PaymentSheetResult) -> Unit = {}
        }
    }
    resultBridge.handler = { latestOnResult(it) }

    val paymentSheet = remember {
        PaymentSheet.Builder { result -> resultBridge.handler(result) }
    }.build()

    var lastPresentedSecret by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pending?.clientSecret, pending?.publishableKey) {
        val p = pending ?: return@LaunchedEffect
        if (p.clientSecret == lastPresentedSecret) return@LaunchedEffect
        lastPresentedSecret = p.clientSecret
        PaymentConfiguration.init(context, p.publishableKey)
        paymentSheet.presentWithPaymentIntent(
            p.clientSecret,
            PaymentSheet.Configuration.Builder(merchantDisplayName = "DiveHub").build(),
        )
        onPresented()
    }
}
