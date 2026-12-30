import DropDown
import UIKit

/// Line Follower settings panel: swipe down to hide, up to show.
final class LineFollowerSettingsView: UIView {
    private static let margin: CGFloat = 12
    private static let fontSize: CGFloat = 15
    private static let rowHeight: CGFloat = 48
    private static let bottomPadding: CGFloat = 8
    private static let headerHeight: CGFloat = 48

    /// The numbers under the settings.
    struct Info {
        let speed: String
        let coverage: String
        let latency: String
        let resolution: String
    }

    var onBluetooth: (() -> Void)?
    var onCamera: (() -> Void)?
    var onStart: (() -> Void)?
    var onStop: (() -> Void)?
    var onCustomColour: (() -> Void)?
    var onCalibrate: (() -> Void)?
    /// Called after every change of the settings, which the screen keeps and applies.
    var onChange: (() -> Void)?
    /// Bottom constraint set by the screen; swipes move it.
    var bottomConstraint: NSLayoutConstraint?
    /// Room for the home indicator below the rows.
    var bottomInset: CGFloat = 0 {
        didSet {
            if bottomInset != oldValue { stackBottom?.constant = -LineFollowerSettingsView.bottomPadding - bottomInset }
        }
    }

    private let settings: LineFollowerSettings
    private let stack = UIStackView()
    private var stackBottom: NSLayoutConstraint?
    private let autoSwitch = UISwitch()
    private let bluetoothButton = UIButton(type: .custom)
    private let cameraButton = UIButton(type: .custom)
    private let colourButton = UIButton(type: .system)
    private let colourBar = UIView()
    private let colourList = DropDown()
    private let calibrateButton = UIButton(type: .system)
    private let vehicleControl = VehicleControl()
    private let speedValue = LineFollowerSettingsView.makeLabel()
    private let coverageValue = LineFollowerSettingsView.makeLabel(alignment: .right)
    private let latencyValue = LineFollowerSettingsView.makeLabel()
    private let resolutionValue = LineFollowerSettingsView.makeLabel(alignment: .right)
    // Left and right motor command.
    private let motorValues = LineFollowerSettingsView.makeLabel()

    init(settings: LineFollowerSettings) {
        self.settings = settings
        super.init(frame: .zero)
        backgroundColor = Colors.freeRoamButtonsColor
        layer.cornerRadius = 15
        layer.maskedCorners = [.layerMinXMinYCorner, .layerMaxXMinYCorner]
        addSwipes()
        let bar = makeBar()
        let header = makeHeader()
        for view in [bar, header, stack] {
            view.translatesAutoresizingMaskIntoConstraints = false
            addSubview(view)
        }
        layoutContent(bar: bar, header: header)
        buildContent()
        refreshColour()
        NotificationCenter.default.addObserver(self, selector: #selector(updateMotorValues), name: .updateSpeedLabel, object: nil)
    }

    deinit {
        NotificationCenter.default.removeObserver(self)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    // MARK: - Updates from the screen

    /// Also flips back when the robot stops by itself or cannot start.
    func setRunning(_ running: Bool) {
        autoSwitch.setOn(running, animated: true)
        // Switching camera mid-drive would stop the robot, so only when stopped.
        cameraButton.isEnabled = !running
        cameraButton.alpha = running ? 0.4 : 1
        calibrateButton.isEnabled = !running
        calibrateButton.alpha = running ? 0.4 : 1
        vehicleControl.setLocked(running)
    }

    func setBluetoothConnected(_ connected: Bool) {
        bluetoothButton.setImage(connected ? Images.bluetoothConnected_v2 : Images.bluetoothDisconnected_v2, for: .normal)
    }

    func setInfo(_ info: Info) {
        speedValue.text = info.speed
        coverageValue.text = info.coverage
        latencyValue.text = info.latency
        resolutionValue.text = info.resolution
    }

    // MARK: - Swipe

    private func addSwipes() {
        for direction in [UISwipeGestureRecognizer.Direction.down, .up] {
            let swipe = UISwipeGestureRecognizer(target: self, action: #selector(swiped))
            swipe.direction = direction
            addGestureRecognizer(swipe)
        }
    }

    @objc private func swiped(_ gesture: UISwipeGestureRecognizer) {
        setCollapsed(gesture.direction == .down)
    }

    /// Collapsed, only the Auto Mode row stays in view.
    func setCollapsed(_ collapsed: Bool) {
        superview?.layoutIfNeeded()
        bottomConstraint?.constant = collapsed ? stack.bounds.height + LineFollowerSettingsView.bottomPadding : 0
        UIView.animate(withDuration: 0.25) {
            // The rows would show behind the home indicator.
            self.stack.alpha = collapsed ? 0 : 1
            self.superview?.layoutIfNeeded()
        }
    }

    // MARK: - Layout

    private func layoutContent(bar: UIView, header: UIView) {
        let margin = LineFollowerSettingsView.margin
        stack.axis = .vertical
        let bottom = stack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -LineFollowerSettingsView.bottomPadding)
        stackBottom = bottom
        NSLayoutConstraint.activate([
            bar.topAnchor.constraint(equalTo: topAnchor, constant: 12),
            bar.centerXAnchor.constraint(equalTo: centerXAnchor),
            bar.widthAnchor.constraint(equalToConstant: adapted(dimensionSize: 50, to: .height)),
            bar.heightAnchor.constraint(equalToConstant: 5),
            header.topAnchor.constraint(equalTo: bar.bottomAnchor, constant: 4),
            // In line with the rows below, which have 8 pt margins.
            header.leadingAnchor.constraint(equalTo: leadingAnchor, constant: margin + 8),
            header.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -(margin + 8)),
            header.heightAnchor.constraint(equalToConstant: LineFollowerSettingsView.headerHeight),
            stack.topAnchor.constraint(equalTo: header.bottomAnchor),
            stack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: margin),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -margin),
            bottom
        ])
    }

    private func makeBar() -> UIView {
        let bar = UIView()
        bar.backgroundColor = Colors.title
        bar.layer.cornerRadius = 2
        return bar
    }

    private func makeHeader() -> UIStackView {
        let auto = LineFollowerSettingsView.makeLabel()
        auto.text = Strings.autoMode
        autoSwitch.onTintColor = Colors.title
        autoSwitch.addTarget(self, action: #selector(autoChanged), for: .valueChanged)
        autoSwitch.setContentCompressionResistancePriority(.required, for: .horizontal)
        for (button, action) in [(bluetoothButton, #selector(bluetoothTapped)), (cameraButton, #selector(cameraTapped))] {
            button.imageView?.contentMode = .scaleAspectFit
            button.addTarget(self, action: action, for: .touchUpInside)
        }
        cameraButton.setImage(Images.frontCamera, for: .normal)
        setBluetoothConnected(isBluetoothConnected)
        for button in [bluetoothButton, cameraButton] {
            button.widthAnchor.constraint(equalToConstant: 40).isActive = true
            button.heightAnchor.constraint(equalToConstant: 40).isActive = true
        }
        let row = UIStackView(arrangedSubviews: [auto, autoSwitch, UIView(), bluetoothButton, cameraButton])
        row.spacing = 8
        row.alignment = .center
        row.setCustomSpacing(20, after: auto)
        row.setCustomSpacing(16, after: bluetoothButton)
        return row
    }

    private func buildContent() {
        speedValue.text = "*** fps"
        stack.addArrangedSubview(makeColourRow())
        stack.addArrangedSubview(makeInfoRow(Strings.speed, speedValue, Strings.lineFollowerCoverage, coverageValue))
        stack.addArrangedSubview(makeInfoRow(Strings.lineFollowerLatency, latencyValue,
                                             Strings.lineFollowerResolution, resolutionValue))
        stack.addArrangedSubview(makeVehicleRow())
    }

    // Controller, drive mode and speed buttons, like on the other robot screens.
    private func makeVehicleRow() -> UIView {
        let row = UIView()
        motorValues.text = "---,---"
        motorValues.font = .systemFont(ofSize: 13.5)
        for view in [vehicleControl, motorValues] {
            view.translatesAutoresizingMaskIntoConstraints = false
            row.addSubview(view)
        }
        NSLayoutConstraint.activate([
            vehicleControl.topAnchor.constraint(equalTo: row.topAnchor, constant: 8),
            vehicleControl.bottomAnchor.constraint(equalTo: row.bottomAnchor),
            // As wide as the panel, so wider than this row.
            vehicleControl.centerXAnchor.constraint(equalTo: row.centerXAnchor),
            motorValues.leadingAnchor.constraint(equalTo: row.leadingAnchor, constant: 8),
            // The buttons start 110 left of the middle.
            motorValues.trailingAnchor.constraint(equalTo: row.centerXAnchor, constant: -114),
            motorValues.centerYAnchor.constraint(equalTo: vehicleControl.topAnchor, constant: 30)
        ])
        return row
    }

    private func makeRow(_ views: [UIView]) -> UIStackView {
        let row = UIStackView(arrangedSubviews: views)
        row.isLayoutMarginsRelativeArrangement = true
        row.directionalLayoutMargins = NSDirectionalEdgeInsets(top: 0, leading: 8, bottom: 0, trailing: 8)
        row.heightAnchor.constraint(equalToConstant: LineFollowerSettingsView.rowHeight).isActive = true
        return row
    }

    // Name, value and a right half, in the same columns in every row.
    private func makeColumns(_ name: UIView, _ value: UIView, _ right: UIView) -> UIStackView {
        let row = makeRow([name, value, right])
        row.setCustomSpacing(4, after: name)
        row.setCustomSpacing(16, after: value)
        value.widthAnchor.constraint(equalTo: name.widthAnchor).isActive = true
        right.widthAnchor.constraint(equalTo: name.widthAnchor, multiplier: 2).isActive = true
        return row
    }

    private func makeInfoRow(_ name: String, _ value: UILabel, _ rightName: String, _ rightValue: UILabel) -> UIStackView {
        rightValue.setContentHuggingPriority(.required, for: .horizontal)
        let right = UIStackView(arrangedSubviews: [LineFollowerSettingsView.makeName(rightName), rightValue])
        return makeColumns(LineFollowerSettingsView.makeName(name), value, right)
    }

    private func makeColourRow() -> UIStackView {
        colourButton.contentHorizontalAlignment = .leading
        colourButton.addTarget(self, action: #selector(colourTapped), for: .touchUpInside)
        setupColourList()
        colourBar.layer.cornerRadius = 4
        // A white line colour must show on the light panel.
        colourBar.layer.borderWidth = 1
        colourBar.layer.borderColor = UIColor.gray.cgColor
        colourBar.translatesAutoresizingMaskIntoConstraints = false
        let barSlot = UIView()
        barSlot.addSubview(colourBar)
        NSLayoutConstraint.activate([
            colourBar.leadingAnchor.constraint(equalTo: barSlot.leadingAnchor),
            colourBar.trailingAnchor.constraint(equalTo: barSlot.trailingAnchor),
            colourBar.centerYAnchor.constraint(equalTo: barSlot.centerYAnchor),
            colourBar.heightAnchor.constraint(equalToConstant: 16)
        ])
        calibrateButton.setTitle(Strings.lineFollowerCalibrate, for: .normal)
        calibrateButton.setTitleColor(Colors.title, for: .normal)
        calibrateButton.titleLabel?.font = .boldSystemFont(ofSize: LineFollowerSettingsView.fontSize)
        calibrateButton.addTarget(self, action: #selector(calibrateTapped), for: .touchUpInside)
        calibrateButton.setContentHuggingPriority(.required, for: .horizontal)
        calibrateButton.setContentCompressionResistancePriority(.required, for: .horizontal)
        let right = UIStackView(arrangedSubviews: [barSlot, calibrateButton])
        right.spacing = 12
        return makeColumns(LineFollowerSettingsView.makeName(Strings.lineFollowerLineColour), colourButton, right)
    }

    // MARK: - Colour

    /// Shows the chosen colour, also after it was changed from outside.
    func refreshColour() {
        var configuration = UIButton.Configuration.plain()
        configuration.title = LineFollowerSettingsView.name(of: settings.preset)
        configuration.baseForegroundColor = Colors.border
        configuration.image = UIImage(systemName: "chevron.down", withConfiguration: UIImage.SymbolConfiguration(pointSize: 11))
        configuration.imagePlacement = .trailing
        configuration.imagePadding = 6
        configuration.contentInsets = .zero
        configuration.titleLineBreakMode = .byTruncatingTail
        configuration.titleTextAttributesTransformer = UIConfigurationTextAttributesTransformer {
            var attributes = $0
            attributes.font = .systemFont(ofSize: LineFollowerSettingsView.fontSize)
            return attributes
        }
        colourButton.configuration = configuration
        colourBar.backgroundColor = displayColour(settings.preset)
    }

    private func displayColour(_ preset: ColorPreset) -> UIColor {
        switch preset {
        case .white: return .white
        case .red: return .red
        case .green: return UIColor(red: 0, green: 160.0 / 255, blue: 0, alpha: 1)
        case .blue: return .blue
        case .yellow: return .yellow
        case .custom:
            return UIColor(red: CGFloat(settings.red) / 255, green: CGFloat(settings.green) / 255,
                           blue: CGFloat(settings.blue) / 255, alpha: 1)
        case .black: return .black
        }
    }

    // Same DropDown list as Model and Object on the Autopilot and Object Tracking panels.
    private func setupColourList() {
        colourList.anchorView = colourButton
        colourList.dataSource = ColorPreset.allCases.map { LineFollowerSettingsView.name(of: $0) }
        colourList.backgroundColor = .systemBackground
        colourList.textColor = .label
        colourList.width = 150
        colourList.selectionAction = { [weak self] index, _ in self?.choose(ColorPreset.allCases[index]) }
    }

    @objc private func colourTapped() {
        // Opens under the name, or above it when there is no room below.
        colourList.bottomOffset = CGPoint(x: 0, y: colourButton.bounds.height)
        // Ticks the colour in use, also after Custom was cancelled.
        colourList.selectRow(at: ColorPreset.allCases.firstIndex(of: settings.preset))
        colourList.show()
    }

    private func choose(_ preset: ColorPreset) {
        // Custom again reopens the colour pop-up.
        if preset == .custom {
            onCustomColour?()
        } else if preset != settings.preset {
            settings.preset = preset
            refreshColour()
            onChange?()
        }
    }

    private static func name(of preset: ColorPreset) -> String {
        switch preset {
        case .black: return Strings.lineFollowerColourBlack
        case .white: return Strings.lineFollowerColourWhite
        case .red: return Strings.lineFollowerColourRed
        case .green: return Strings.lineFollowerColourGreen
        case .blue: return Strings.lineFollowerColourBlue
        case .yellow: return Strings.lineFollowerColourYellow
        case .custom: return Strings.lineFollowerColourCustom
        }
    }

    // MARK: - Actions

    @objc private func bluetoothTapped() { onBluetooth?() }
    @objc private func cameraTapped() { onCamera?() }
    @objc private func calibrateTapped() { onCalibrate?() }

    @objc private func updateMotorValues(_ notification: Notification) {
        motorValues.text = notification.object as? String
    }

    @objc private func autoChanged(_ sender: UISwitch) {
        if sender.isOn { onStart?() } else { onStop?() }
    }

    // MARK: - Factories

    private static func makeLabel(alignment: NSTextAlignment = .natural) -> UILabel {
        let label = UILabel()
        label.font = .systemFont(ofSize: fontSize)
        label.textColor = Colors.border
        label.textAlignment = alignment
        // Long words in some languages.
        label.adjustsFontSizeToFitWidth = true
        label.minimumScaleFactor = 0.7
        return label
    }

    private static func makeName(_ text: String) -> UILabel {
        let label = makeLabel()
        label.text = text
        return label
    }
}
