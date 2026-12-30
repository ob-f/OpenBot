import UIKit

/// Says what to tap next while calibrating.
final class LineCalibrationCard: UIView {
    var onCancel: (() -> Void)?
    private let label = UILabel()

    init() {
        super.init(frame: .zero)
        backgroundColor = Colors.freeRoamButtonsColor
        layer.cornerRadius = 12
        label.font = .systemFont(ofSize: 18)
        label.textColor = Colors.border
        label.numberOfLines = 0
        let cancel = UIButton(type: .system)
        cancel.setTitle(Strings.cancel, for: .normal)
        cancel.setTitleColor(Colors.title, for: .normal)
        cancel.titleLabel?.font = .boldSystemFont(ofSize: 15)
        cancel.addTarget(self, action: #selector(cancelTapped), for: .touchUpInside)
        cancel.setContentHuggingPriority(.required, for: .horizontal)
        cancel.setContentCompressionResistancePriority(.required, for: .horizontal)
        let row = UIStackView(arrangedSubviews: [label, cancel])
        row.spacing = 16
        row.alignment = .center
        row.translatesAutoresizingMaskIntoConstraints = false
        addSubview(row)
        NSLayoutConstraint.activate([
            cancel.heightAnchor.constraint(equalToConstant: 48),
            row.topAnchor.constraint(equalTo: topAnchor, constant: 4),
            row.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -4),
            row.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 16),
            row.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -16)
        ])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func show(_ text: String) {
        label.text = text
        isHidden = false
        UIAccessibility.post(notification: .announcement, argument: text)
    }

    @objc private func cancelTapped() { onCancel?() }
}
