package com.ward.expensetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.ward.expensetracker.feature.transactions.presentation.ui.AddTransactionScreen
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionViewModel
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val addTransactionViewModel: AddTransactionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ExpenseTrackerTheme {
                AddTransactionScreen(
                    viewModel = addTransactionViewModel,
                    onBack = ::finish,
                    onSuccess = {},
                )
            }
        }
    }
}
