import SwiftUI

/// One button per string of the active preset. Tapping sets the target.
struct StringButtons: View {
    let notes: [Int32]
    @Binding var selected: Int
    let tuned: Set<Int>

    var body: some View {
        HStack(spacing: 8) {
            ForEach(notes.indices, id: \.self) { index in
                NoteChip(label: Note.name(notes[index]), isSelected: index == selected, isTuned: tuned.contains(index)) {
                    selected = index
                }
                .accessibilityLabel("String \(notes.count - index), \(Note.fullName(notes[index]))")
            }
        }
    }
}

/// Shared square button for a note name. Used by `StringButtons` and `NotePicker`.
struct NoteChip: View {
    let label: String
    let isSelected: Bool
    var isTuned = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(.title3.weight(.semibold))
                .frame(maxWidth: .infinity, minHeight: 44)
                .foregroundStyle(isSelected || isTuned ? Color.white : Color.primary)
                .background(background, in: .rect(cornerRadius: 10))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityValue(isTuned ? "Tuned" : "")
    }

    private var background: AnyShapeStyle {
        switch (isTuned, isSelected) {
        case (true, true): AnyShapeStyle(TuningPanel.color(cents: 0))
        case (true, false): AnyShapeStyle(Color(hue: 0.33, saturation: 0.75, brightness: 0.5))
        case (false, true): AnyShapeStyle(Color.accentColor)
        case (false, false): AnyShapeStyle(.quaternary.opacity(0.6))
        }
    }
}

#Preview {
    @Previewable @State var selected = 0
    StringButtons(notes: Preset.all[1].notes, selected: $selected, tuned: [0, 2])
        .padding()
}
