import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

@main
struct RestWidgetBundle: WidgetBundle {
    var body: some Widget { RestLiveActivity() }
}

/// La cuenta atrás del descanso en la pantalla de bloqueo y en la Isla dinámica. `Text(timerInterval:)` la pinta el
/// sistema solo: la app no manda nada cada segundo. Al pasar `end` la actividad queda obsoleta (`staleDate`) y dice
/// «Descanso terminado».
struct RestLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: RestAttributes.self) { context in
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(context.isStale ? context.state.done : "Descanso").font(.headline)
                        Text(context.state.next).font(.subheadline).foregroundStyle(.secondary)
                    }
                    Spacer()
                    if !context.isStale { RestTimer(state: context.state).font(.largeTitle.monospacedDigit().bold()) }
                }
                if !context.isStale { RestButtons() }
            }
            .padding()
            .activityBackgroundTint(Color(.systemBackground))
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Text(context.isStale ? context.state.done : "Descanso").font(.headline)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    if !context.isStale { RestTimer(state: context.state).font(.title2.monospacedDigit().bold()) }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 8) {
                        Text(context.state.next).font(.subheadline).foregroundStyle(.secondary)
                        if !context.isStale { RestButtons() }
                    }
                }
            } compactLeading: {
                Image(systemName: "timer")
            } compactTrailing: {
                if context.isStale { Image(systemName: "checkmark") } else {
                    RestTimer(state: context.state).monospacedDigit().frame(width: 48)
                }
            } minimal: {
                Image(systemName: context.isStale ? "checkmark" : "timer")
            }
        }
    }
}

private struct RestTimer: View {
    let state: RestAttributes.ContentState

    var body: some View {
        // El intervalo nunca va al revés: +15 s o −15 s dejan `end` entre ahora y `start`
        Text(timerInterval: state.start...max(state.start, state.end), countsDown: true)
            .multilineTextAlignment(.trailing)
    }
}

private struct RestButtons: View {
    var body: some View {
        HStack(spacing: 12) {
            Button(intent: AddRestIntent()) { Text("+15 s").frame(maxWidth: .infinity, minHeight: 44) }
                .buttonStyle(.bordered)
            Button(intent: SkipRestIntent()) { Text("Saltar").frame(maxWidth: .infinity, minHeight: 44) }
                .buttonStyle(.borderedProminent)
        }
    }
}
