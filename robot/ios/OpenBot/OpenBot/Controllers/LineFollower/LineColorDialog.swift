import UIKit

/// Pop-up to pick the custom line colour by picker or R, G, B (0-255), styled like the language picker.
final class LineColorDialog: UIViewController, UITextFieldDelegate {
    // Yellow: the pop-up always starts with it.
    static let defaultRgb = [255, 255, 0]
    private static let margin: CGFloat = 16
    private static let landscapePickerWidth: CGFloat = 220

    private let onPick: (Int, Int, Int) -> Void
    private let card = UIView()
    private let swatch = UIView()
    private let picker = ColorPickerView()
    private let fields = (0..<3).map { _ in UITextField() }
    private let body = UIStackView()
    private let side = UIStackView()
    private lazy var inputs = makeInputs()
    private var cardCenterY: NSLayoutConstraint!
    private var cardWidth: NSLayoutConstraint!
    private var pickerWidth: NSLayoutConstraint!
    private var arrangedLandscape: Bool?
    private var fromPicker = false

    init(onPick: @escaping (Int, Int, Int) -> Void) {
        self.onPick = onPick
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .overFullScreen
        modalTransitionStyle = .crossDissolve
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    deinit {
        NotificationCenter.default.removeObserver(self)
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor.black.withAlphaComponent(0.4)
        addDismissArea()
        setupSwatch()
        setupFields()
        setupPicker()
        setupCard()
        showColor(red: LineColorDialog.defaultRgb[0], green: LineColorDialog.defaultRgb[1], blue: LineColorDialog.defaultRgb[2])
        NotificationCenter.default.addObserver(self, selector: #selector(keyboardChanged), name: UIResponder.keyboardWillChangeFrameNotification, object: nil)
    }

    // Layout follows the real size, also after a rotation.
    override func viewWillLayoutSubviews() {
        super.viewWillLayoutSubviews()
        arrange(landscape: view.bounds.width > view.bounds.height)
    }

    // Tapping outside the card cancels.
    private func addDismissArea() {
        let area = UIButton(type: .custom)
        area.frame = view.bounds
        area.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        area.addTarget(self, action: #selector(cancel), for: .touchUpInside)
        view.addSubview(area)
    }

    private func setupSwatch() {
        swatch.layer.cornerRadius = 8
        swatch.layer.borderWidth = 1
        swatch.layer.borderColor = Colors.border?.withAlphaComponent(0.3).cgColor
        swatch.heightAnchor.constraint(equalToConstant: 44).isActive = true
    }

    private func setupFields() {
        let toolbar = UIToolbar()
        toolbar.sizeToFit()
        toolbar.items = [UIBarButtonItem(barButtonSystemItem: .flexibleSpace, target: nil, action: nil),
                         UIBarButtonItem(barButtonSystemItem: .done, target: self, action: #selector(hideKeyboard))]
        for field in fields {
            field.keyboardType = .numberPad
            field.textAlignment = .center
            field.textColor = Colors.border
            field.font = .systemFont(ofSize: 17)
            field.layer.borderColor = Colors.border?.cgColor
            field.layer.borderWidth = 1
            field.layer.cornerRadius = 5
            field.delegate = self
            field.inputAccessoryView = toolbar
            field.heightAnchor.constraint(equalToConstant: 40).isActive = true
            field.addTarget(self, action: #selector(fieldChanged), for: .editingChanged)
        }
    }

    private func setupPicker() {
        picker.onColorChanged = { [weak self] color in self?.pickerChanged(color) }
        picker.translatesAutoresizingMaskIntoConstraints = false
        pickerWidth = picker.widthAnchor.constraint(equalToConstant: LineColorDialog.landscapePickerWidth)
        // Shrinks before the card gets taller than the screen.
        let height = picker.heightAnchor.constraint(equalTo: picker.widthAnchor, multiplier: 0.55, constant: 40)
        height.priority = .defaultHigh
        height.isActive = true
        picker.heightAnchor.constraint(greaterThanOrEqualToConstant: 100).isActive = true
    }

    private func setupCard() {
        card.backgroundColor = Colors.bdColor ?? .white
        card.layer.cornerRadius = 12
        card.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(card)
        side.axis = .vertical
        side.spacing = 12
        body.spacing = LineColorDialog.margin
        let content = UIStackView(arrangedSubviews: [makeTitle(), body, makeButtons()])
        content.axis = .vertical
        content.spacing = 16
        content.translatesAutoresizingMaskIntoConstraints = false
        card.addSubview(content)
        let margin = LineColorDialog.margin
        cardCenterY = card.centerYAnchor.constraint(equalTo: view.centerYAnchor)
        // Gives way only to the screen edges, so the picker shrinks first.
        cardCenterY.priority = .init(999)
        cardWidth = card.widthAnchor.constraint(equalToConstant: 420)
        cardWidth.priority = .defaultHigh
        NSLayoutConstraint.activate([
            cardCenterY,
            cardWidth,
            card.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            card.leadingAnchor.constraint(greaterThanOrEqualTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 24),
            card.trailingAnchor.constraint(lessThanOrEqualTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -24),
            card.topAnchor.constraint(greaterThanOrEqualTo: view.safeAreaLayoutGuide.topAnchor, constant: 8),
            card.bottomAnchor.constraint(lessThanOrEqualTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -8),
            content.topAnchor.constraint(equalTo: card.topAnchor, constant: margin),
            content.bottomAnchor.constraint(equalTo: card.bottomAnchor, constant: -margin),
            content.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: margin),
            content.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -margin)
        ])
    }

    private func makeTitle() -> UILabel {
        let title = UILabel()
        title.text = Strings.lineFollowerCustomTitle
        title.textColor = Colors.border
        title.font = .boldSystemFont(ofSize: 18)
        title.numberOfLines = 0
        return title
    }

    // Landscape puts the picker beside the rest on a short screen.
    private func arrange(landscape: Bool) {
        if arrangedLandscape == landscape { return }
        arrangedLandscape = landscape
        for view in body.arrangedSubviews + side.arrangedSubviews { view.removeFromSuperview() }
        side.removeFromSuperview()
        pickerWidth.isActive = landscape
        cardWidth.constant = landscape ? 560 : 420
        if landscape {
            side.addArrangedSubview(swatch)
            side.addArrangedSubview(inputs)
            body.axis = .horizontal
            body.spacing = LineColorDialog.margin
            body.alignment = .center
            body.addArrangedSubview(picker)
            body.addArrangedSubview(side)
        } else {
            body.axis = .vertical
            body.spacing = 12
            body.alignment = .fill
            body.addArrangedSubview(swatch)
            body.addArrangedSubview(picker)
            body.addArrangedSubview(inputs)
        }
    }

    // Each box has its name above it, so it stays clear once a number is typed.
    private func makeInputs() -> UIStackView {
        let names = [Strings.lineFollowerRed, Strings.lineFollowerGreen, Strings.lineFollowerBlue]
        let columns = fields.enumerated().map { i, field -> UIStackView in
            let name = UILabel()
            name.text = names[i]
            name.textColor = Colors.border
            name.font = .systemFont(ofSize: 13.5)
            name.textAlignment = .center
            let column = UIStackView(arrangedSubviews: [name, field])
            column.axis = .vertical
            column.spacing = 4
            return column
        }
        let row = UIStackView(arrangedSubviews: columns)
        row.spacing = 12
        row.distribution = .fillEqually
        return row
    }

    private func makeButtons() -> UIStackView {
        let cancelButton = LineColorDialog.makeButton(Strings.cancel, color: Colors.titleDeactivated)
        cancelButton.addTarget(self, action: #selector(cancel), for: .touchUpInside)
        let ok = LineColorDialog.makeButton(Strings.okAction, color: Colors.title)
        ok.addTarget(self, action: #selector(confirm), for: .touchUpInside)
        let row = UIStackView(arrangedSubviews: [cancelButton, ok])
        row.spacing = 12
        row.distribution = .fillEqually
        return row
    }

    // Filled button like the language picker's.
    private static func makeButton(_ title: String, color: UIColor?) -> UIButton {
        let button = UIButton(type: .system)
        button.setTitle(title, for: .normal)
        button.setTitleColor(.white, for: .normal)
        button.titleLabel?.font = .boldSystemFont(ofSize: 16)
        button.backgroundColor = color
        button.layer.cornerRadius = 8
        button.heightAnchor.constraint(equalToConstant: 44).isActive = true
        return button
    }

    private func showColor(red: Int, green: Int, blue: Int) {
        let values = [red, green, blue]
        for (i, field) in fields.enumerated() { field.text = String(values[i]) }
        updateColor()
    }

    // Number from a field, kept in 0-255; empty counts as 0.
    private func value(_ field: UITextField) -> Int {
        max(0, min(255, Int(field.text ?? "") ?? 0))
    }

    private func currentColor() -> UIColor {
        UIColor(red: CGFloat(value(fields[0])) / 255, green: CGFloat(value(fields[1])) / 255,
                blue: CGFloat(value(fields[2])) / 255, alpha: 1)
    }

    private func updateColor() {
        let color = currentColor()
        swatch.backgroundColor = color
        if !fromPicker { picker.setColor(color) }
    }

    // Moving the picker fills the R, G, B boxes.
    private func pickerChanged(_ color: UIColor) {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        color.getRed(&r, green: &g, blue: &b, alpha: &a)
        fromPicker = true
        fields[0].text = String(Int((r * 255).rounded()))
        fields[1].text = String(Int((g * 255).rounded()))
        fields[2].text = String(Int((b * 255).rounded()))
        updateColor()
        fromPicker = false
    }

    @objc private func fieldChanged() {
        updateColor()
    }

    func textField(_ textField: UITextField, shouldChangeCharactersIn range: NSRange, replacementString string: String) -> Bool {
        let current = textField.text ?? ""
        guard let swiftRange = Range(range, in: current) else { return false }
        let next = current.replacingCharacters(in: swiftRange, with: string)
        return next.count <= 3 && next.allSatisfy { $0.isNumber }
    }

    @objc private func hideKeyboard() {
        view.endEditing(true)
    }

    @objc private func cancel() {
        dismiss(animated: true)
    }

    @objc private func confirm() {
        let r = value(fields[0]), g = value(fields[1]), b = value(fields[2])
        dismiss(animated: true) { [onPick] in onPick(r, g, b) }
    }

    // Lifts the card above the keyboard.
    @objc private func keyboardChanged(_ notification: Notification) {
        guard let end = (notification.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? NSValue)?.cgRectValue else { return }
        let keyboardTop = view.convert(end, from: nil).minY
        let restingBottom = view.bounds.midY + card.bounds.height / 2
        let room = card.frame.minY - cardCenterY.constant - view.safeAreaInsets.top
        let lift = max(0, min(restingBottom - keyboardTop + 8, room))
        cardCenterY.constant = keyboardTop >= view.bounds.height ? 0 : -lift
        UIView.animate(withDuration: 0.25) { self.view.layoutIfNeeded() }
    }
}
