import Shared
import SwiftUI

struct DataSourceErrorsSheet: View {
    @ObservedObject var viewModel: LiveVehiclesViewModel
    @ObservedObject var alertViewModel: AlertViewModel
    @Environment(\.dismiss) private var dismiss
    
    @State private var isRetrying = false
    
    var body: some View {
        NavigationStack {
            List {
                Section {
                    if let error = alertViewModel.error {
                        ErrorRow(
                            title: "Alertes TCL",
                            icon: "exclamationmark.triangle.fill",
                            error: error,
                            isRetrying: isRetrying
                        ) {
                            retryAlerts()
                        }
                    }
                    
                    if let error = viewModel.error {
                        ErrorRow(
                            title: "Véhicules en temps réel",
                            icon: "bus.fill",
                            error: error,
                            isRetrying: isRetrying
                        ) {
                            retryVehicles()
                        }
                    }
                } header: {
                    Text("Sources de données en erreur")
                } footer: {
                    Text(DataOutage.companion.OUTLOOK)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                
                Section {
                    Button {
                        retryAll()
                    } label: {
                        HStack {
                            Image(systemName: "arrow.clockwise")
                            Text("Réessayer toutes les sources")
                            
                            if isRetrying {
                                Spacer()
                                ProgressView()
                                    .scaleEffect(0.8)
                            }
                        }
                    }
                    .disabled(isRetrying)
                }
            }
            .navigationTitle("Erreurs de chargement")
            .navigationBarTitleDisplayMode(.inline)
            // Tout est revenu : plus rien à dire ici
            .onChange(of: viewModel.error == nil && alertViewModel.error == nil) { _, isBack in
                if isBack { dismiss() }
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Fermer") {
                        dismiss()
                    }
                }
            }
        }
    }
    
    private func retryAlerts() {
        guard !isRetrying else { return }
        isRetrying = true
        
        Task(priority: .userInitiated) {
            await alertViewModel.loadAlerts()
            await MainActor.run {
                isRetrying = false
            }
        }
    }
    
    private func retryVehicles() {
        guard !isRetrying else { return }
        isRetrying = true
        
        Task(priority: .userInitiated) {
            await viewModel.loadVehicles()
            await MainActor.run {
                isRetrying = false
            }
        }
    }
    
    private func retryAll() {
        guard !isRetrying else { return }
        isRetrying = true
        
        Task(priority: .userInitiated) {
            async let alertsTask: () = alertViewModel.loadAlerts()
            async let vehiclesTask: () = viewModel.loadVehicles()
            _ = await (alertsTask, vehiclesTask)
            
            await MainActor.run {
                isRetrying = false
            }
        }
    }
}

struct ErrorRow: View {
    let title: String
    let icon: String
    let error: String
    let isRetrying: Bool
    let onRetry: () -> Void
    
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 20))
                .foregroundStyle(Color.appWarning)
                .frame(width: 32)
            
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.system(size: 15, weight: .medium))
                
                Text(DataOutage.companion.of(error: error).message)
                    .font(.system(size: 13))
                    .foregroundStyle(.secondary)
            }
            
            Spacer()
            
            Button {
                onRetry()
            } label: {
                if isRetrying {
                    ProgressView()
                        .scaleEffect(0.8)
                } else {
                    Image(systemName: "arrow.clockwise.circle.fill")
                        .font(.system(size: 24))
                        .foregroundStyle(Color.appAccent)
                }
            }
            .buttonStyle(.plain)
            .disabled(isRetrying)
        }
        .padding(.vertical, 4)
    }
}

#Preview {
    DataSourceErrorsSheet(
        viewModel: LiveVehiclesViewModel(),
        alertViewModel: AlertViewModel()
    )
}
