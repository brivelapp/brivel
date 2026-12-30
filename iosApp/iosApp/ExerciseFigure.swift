import SwiftUI
import Shared

// Los dibujos de los ejercicios, como Figure.kt de Android y Figure.tsx de la web: el núcleo decide las marcas
// (FigureG.kt) y aquí se pintan con el color de su papel

/// Las marcas sobre su rejilla: 48 × 48 el muñeco, 40 × 80 el mapa.
private struct FigureMarks: View {
    let marks: [Mark]
    let width: CGFloat
    var grid = CGSize(width: 48, height: 48)

    var body: some View {
        Canvas { context, _ in
            let k = width / grid.width
            for m in marks {
                let shade = GraphicsContext.Shading.color(Palette.figure[m.role] ?? Palette.text)
                if m.d.isEmpty {
                    let r = CGFloat(m.r) * k
                    context.fill(Path(ellipseIn: CGRect(x: CGFloat(m.x) * k - r, y: CGFloat(m.y) * k - r, width: 2 * r, height: 2 * r)), with: shade)
                    continue
                }
                for line in FiguresKt.polylines(path: m.d) {
                    var path = Path()
                    path.addLines(line.map { CGPoint(x: CGFloat(truncating: $0.first!) * k, y: CGFloat(truncating: $0.second!) * k) })
                    if m.fill {
                        path.closeSubpath()
                        context.fill(path, with: shade)
                    } else {
                        context.stroke(path, with: shade, style: StrokeStyle(lineWidth: CGFloat(m.w) * k, lineCap: .round, lineJoin: .round))
                    }
                }
            }
        }
        .frame(width: width, height: width * grid.height / grid.width)
        .accessibilityHidden(true)
    }
}

/// Icono de un ejercicio: su postura final.
struct ExerciseFigure: View {
    @EnvironmentObject var model: AppModel
    let name: String
    let size: CGFloat

    var body: some View {
        if let figure = model.core.exerciseFigure(name: name) { FigureMarks(marks: figure.end, width: size) }
    }
}

/// La figura entera: inicio → final y el mapa de lo que trabaja, delante y detrás.
struct ExerciseFigureFull: View {
    @EnvironmentObject var model: AppModel
    let name: String

    private func pose(_ marks: [Mark], _ label: String) -> some View {
        VStack(spacing: 0) {
            FigureMarks(marks: marks, width: 80)
            Source(text: label)
        }
    }

    var body: some View {
        if let f = model.core.exerciseFigure(name: name) {
            FitRow(spacing: Space.text) {
                pose(f.start, f.startLabel)
                Glyph(name: "arrow_right", size: 20, color: Palette.muted).accessibilityHidden(true)
                pose(f.end, f.endLabel)
                HStack(spacing: Space.text) {
                    FigureMarks(marks: f.front, width: 26, grid: CGSize(width: 40, height: 80))
                    FigureMarks(marks: f.back, width: 26, grid: CGSize(width: 40, height: 80))
                }
            }
        }
    }
}
