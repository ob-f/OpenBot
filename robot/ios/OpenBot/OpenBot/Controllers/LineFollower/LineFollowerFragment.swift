import AVFoundation
import UIKit

/// Line Follower: follows a coloured line seen by the camera and drives the robot along it.
class LineFollowerFragment: CameraController {
    private static let uiUpdateIntervalMs: Int64 = 500
    private static let watchdogInterval: TimeInterval = 0.1
    // Stop is sent again on this many watchdog ticks (0.3 s).
    private static let stopRepeatTicks = 3
    // Slower than this for lowFpsStopMs stops the robot.
    private static let minFps = 5.0
    private static let lowFpsStopMs: Int64 = 1000
    // Faster frames are skipped to save battery.
    private static let maxFps: Int64 = 30
    // Controller drive input above this takes over.
    private static let manualOverrideMin: Float = 0.05
    // Commands are real motor power: no Slow / Normal / Fast scaling.
    private static let motorScale = SpeedMode.FAST.rawValue
    // Robot type unknown: ask the board again after this long.
    private static let typeRequestIntervalMs: Int64 = 2000

    private let bluetooth = bluetoothDataController.shared
    private let gameController = GameController.shared
    private let webSocketMsgHandler = WebSocketMessageHandler()
    private let overlay = LineOverlayView()
    private let calibrationCard = LineCalibrationCard()
    private var panel: LineFollowerSettingsView!
    private var settings = LineFollowerSettings()
    // Main thread only.
    private var calibrating = false
    // Colour of the line tapped while calibrating; nil until then.
    private var lineSample: Int?

    // State changes and motor commands run under driveLock.
    private let driveLock = NSLock()
    private let controller = LineFollowerController()
    private let limiter = MotorCommandLimiter()
    // Forward speed of this run, as a share of full power.
    private var runSpeed = 0.0
    // Watchdog ticks left that repeat the stop, in case a Bluetooth write was dropped.
    private var stopRepeats = 0
    private var lowFpsSinceMs: Int64 = 0
    // Main thread only.
    private var lastTypeRequestMs: Int64 = 0

    // Processing queue state.
    private let processingQueue = DispatchQueue(label: "openbot.linefollower.processingqueue")
    private let streamQueue = DispatchQueue(label: "openbot.linefollower.streamqueue")
    private let pipeline = LineFramePipeline()
    private let timing = LineFollowerTiming()
    private var lastUiUpdateMs: Int64 = 0

    // Read from more than one thread, under stateLock.
    private let stateLock = NSLock()
    private var frameBusy = false
    private var processedMs: Int64 = 0

    private var watchdog: Timer?

    // MARK: - Lifecycle

    override func viewDidLoad() {
        super.viewDidLoad()
        createCameraView()
        loadSettings()
        view.addSubview(overlay)
        setupPanel()
        setupCalibrationCard()
        setupNavigationBarItem()
        observeNotifications()
        updateStateUi()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        gameController.resetControl = false
        gameController.allowDrive = { [weak self] control in self?.allowManualDrive(control) ?? true }
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        panel.setBluetoothConnected(isBluetoothConnected)
        watchdog?.invalidate()
        // Common mode: the safety checks keep running while the colour list is scrolled.
        let timer = Timer(timeInterval: LineFollowerFragment.watchdogInterval, repeats: true) { [weak self] _ in
            self?.checkWatchdog()
        }
        RunLoop.main.add(timer, forMode: .common)
        watchdog = timer
    }

    // Safety: no motor command survives leaving the screen.
    override func viewWillDisappear(_ animated: Bool) {
        watchdog?.invalidate()
        watchdog = nil
        stopOnLeave()
        gameController.resetControl = true
        gameController.allowDrive = nil
        gameController.modesLocked = false
        super.viewWillDisappear(animated)
    }

    // Like Android onPause: leaving the screen or the app always stops the motors.
    private func stopOnLeave() {
        stopCalibration()
        if controller.state.isRunning {
            stopRobot(.paused)
        } else {
            driveLock.lock()
            sendStop()
            driveLock.unlock()
        }
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        if isMovingFromParent { stopSession() }
    }

    // Full-screen picture like the other screens; the panel floats over it.
    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        // The mark would be at the wrong place after a rotation.
        if overlay.frame != view.bounds { overlay.showTapMark(nil) }
        overlay.frame = view.bounds
        overlay.statusInsets = view.safeAreaInsets
        panel.bottomInset = view.safeAreaInsets.bottom
    }

    deinit {
        NotificationCenter.default.removeObserver(self)
    }

    // MARK: - Setup

    private func loadSettings() {
        settings = preferencesManager.getLineFollowerSettings()
        pushSettings()
    }

    private func setupPanel() {
        panel = LineFollowerSettingsView(settings: settings)
        panel.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(panel)
        // Same width and place as the Autopilot panel, but only as high as its rows.
        let bottom = panel.bottomAnchor.constraint(equalTo: view.bottomAnchor)
        NSLayoutConstraint.activate([
            panel.widthAnchor.constraint(equalToConstant: width),
            panel.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor),
            bottom
        ])
        panel.bottomConstraint = bottom
        panel.onChange = { [weak self] in
            self?.stopCalibration()
            self?.pushSettings()
        }
        panel.onStart = { [weak self] in self?.startRobot() }
        panel.onStop = { [weak self] in self?.stopRobot(.user) }
        panel.onBluetooth = { [weak self] in self?.openBluetoothSettings() }
        panel.onCamera = { [weak self] in
            // Both samples must come from the same camera.
            self?.stopCalibration()
            self?.switchCameraView()
        }
        panel.onCustomColour = { [weak self] in
            self?.stopCalibration()
            self?.showColourDialog()
        }
        panel.onCalibrate = { [weak self] in self?.startCalibration() }
    }

    private func setupCalibrationCard() {
        calibrationCard.isHidden = true
        calibrationCard.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(calibrationCard)
        let safe = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            calibrationCard.topAnchor.constraint(equalTo: safe.topAnchor, constant: 12),
            calibrationCard.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 12),
            calibrationCard.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -12)
        ])
        calibrationCard.onCancel = { [weak self] in
            self?.stopCalibration()
            self?.panel.setCollapsed(false)
        }
    }

    private func setupNavigationBarItem() {
        guard let icon = UIImage(named: "back")?.withRenderingMode(.alwaysOriginal) else { return }
        navigationItem.leftBarButtonItem = UIBarButtonItem(image: icon, title: Strings.LineFollower, target: self,
                                                           action: #selector(back(sender:)), titleColor: Colors.navigationColor ?? .white)
    }

    private func observeNotifications() {
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(bluetoothChanged), name: .bluetoothConnected, object: nil)
        center.addObserver(self, selector: #selector(bluetoothChanged), name: .bluetoothDisconnected, object: nil)
        center.addObserver(self, selector: #selector(updateDataFromControllerApp), name: .updateStringFromControllerApp, object: nil)
        center.addObserver(self, selector: #selector(updateLightsCommandFromControllerApp), name: .updateLightsCommandFromControllerApp, object: nil)
        center.addObserver(self, selector: #selector(toggleRun), name: .toggleNetworks, object: nil)
        center.addObserver(self, selector: #selector(appWillResignActive), name: UIApplication.willResignActiveNotification, object: nil)
    }

    // Home, app switcher or closing the app.
    @objc private func appWillResignActive() {
        stopOnLeave()
    }

    // MARK: - Settings

    private func pushSettings() {
        pipeline.apply(settings.activeRange())
        // Every change is kept at once; no Save button.
        preferencesManager.setLineFollowerSettings(settings)
    }

    private func showColourDialog() {
        let dialog = LineColorDialog { [weak self] red, green, blue in
            guard let self = self else { return }
            self.settings.setCustomRgb(red, green, blue)
            self.settings.preset = .custom
            self.panel.refreshColour()
            self.pushSettings()
        }
        present(dialog, animated: true)
    }

    // MARK: - Calibration

    // The user taps the line, then the floor.
    private func startCalibration() {
        if controller.state == .idle {
            showHint(Strings.lineFollowerCameraNotReady)
            return
        }
        calibrating = true
        askForLine(Strings.lineFollowerCalibrateTapLine)
        overlay.onTap = { [weak self] place in self?.calibrationTapped(place) }
        panel.setCollapsed(true)
    }

    private func askForLine(_ text: String) {
        lineSample = nil
        overlay.showTapMark(nil)
        calibrationCard.show(text)
    }

    private func stopCalibration() {
        if !calibrating { return }
        calibrating = false
        overlay.onTap = nil
        overlay.showTapMark(nil)
        calibrationCard.isHidden = true
    }

    private func calibrationTapped(_ place: CGPoint) {
        // Nil beside the picture.
        guard let point = overlay.imagePoint(at: place),
              let sample = pipeline.colour(atX: point.x, y: point.y) else { return }
        guard let line = lineSample else {
            lineSample = sample
            overlay.showTapMark(place)
            calibrationCard.show(Strings.lineFollowerCalibrateTapFloor)
            return
        }
        guard let range = LineCalibration.between(line: line, floor: sample) else {
            askForLine(Strings.lineFollowerCalibrateTooAlike)
            return
        }
        settings.calibrated[settings.preset] = range
        pushSettings()
        // The panel stays down, so the user sees the result.
        stopCalibration()
        showHint(Strings.lineFollowerCalibrateDone, seconds: 3.5)
    }

    // MARK: - Start and stop

    private func startRobot() {
        stopCalibration()
        if !isBluetoothConnected {
            showHint(Strings.lineFollowerConnectFirst)
            // Puts the Auto Mode switch back off.
            updateStateUi()
            return
        }
        pipeline.requestReset()
        driveLock.lock()
        limiter.reset()
        let started = controller.start()
        lowFpsSinceMs = 0
        if started { runSpeed = Double(gameController.selectedSpeedMode.rawValue / LineFollowerFragment.motorScale) }
        driveLock.unlock()
        updateStateUi()
        if started {
            // So the first stick command after the run is never skipped as a repeat.
            gameController.vehicleControl = Control()
            // The open panel hides the line; Auto Mode stays in reach to stop.
            panel.setCollapsed(true)
        } else {
            showHint(Strings.lineFollowerCameraNotReady)
        }
    }

    // Override leaves the motors to the controller.
    private func stopRobot(_ reason: LineFollowerState.StopReason) {
        driveLock.lock()
        controller.stop(reason)
        if reason != .manualOverride { sendStop() }
        driveLock.unlock()
        updateStateUi()
    }

    @objc private func toggleRun() {
        DispatchQueue.main.async {
            if self.controller.state.isRunning { self.stopRobot(.user) } else { self.startRobot() }
        }
    }

    private func checkWatchdog() {
        updateRobotType()
        driveLock.lock()
        let stopped = controller.check(nowMs: LineFollowerFragment.nowMs(), lastFrameMs: lastProcessedMs, connected: isBluetoothConnected)
        if stopped {
            sendStop()
        } else if stopRepeats > 0 && !controller.state.isRunning {
            stopRepeats -= 1
            bluetooth.sendData(payload: "c0,0\n")
        }
        driveLock.unlock()
        if stopped { updateStateUi() }
    }

    // MARK: - Motors

    // The type is only known once the board answers its `f` request, so ask again until it does.
    private func updateRobotType() {
        guard isBluetoothConnected else { return }
        if let type = LineFollowerController.robotType(fromInfo: bluetooth.robotInfo) {
            controller.setCarSteering(type == "RC_CAR")
            return
        }
        let now = LineFollowerFragment.nowMs()
        if now - lastTypeRequestMs < LineFollowerFragment.typeRequestIntervalMs { return }
        lastTypeRequestMs = now
        bluetooth.sendData(payload: "f\n")
    }

    // Caller holds driveLock.
    private func sendStop() {
        limiter.reset()
        // Same path as drive commands; the robot only accepts write-without-response.
        bluetooth.sendData(payload: "c0,0\n")
        showMotorValues(0, 0)
        stopRepeats = LineFollowerFragment.stopRepeatTicks
    }

    // Caller holds driveLock.
    private func sendMotor(_ control: Control) {
        let left = Int((max(-1, min(1, control.getLeft())) * LineFollowerFragment.motorScale).rounded())
        let right = Int((max(-1, min(1, control.getRight())) * LineFollowerFragment.motorScale).rounded())
        bluetooth.sendData(payload: "c\(left),\(right)\n")
        showMotorValues(left, right)
        stopRepeats = 0
    }

    private func showMotorValues(_ left: Int, _ right: Int) {
        DispatchQueue.main.async {
            NotificationCenter.default.post(name: .updateSpeedLabel, object: "\(left),\(right)")
        }
    }

    // MARK: - Camera frames

    // Small pictures like Android's 320x180 analysis size: less to copy and shrink every frame.
    override func preferredSessionPreset() -> AVCaptureSession.Preset {
        .iFrame960x540
    }

    // Keeps adjusting while the robot drives into shadows or light, like Android's camera.
    override func configureCaptureDevice(_ device: AVCaptureDevice) {
        do {
            try device.lockForConfiguration()
        } catch {
            return
        }
        if device.isFocusModeSupported(.continuousAutoFocus) {
            device.focusMode = .continuousAutoFocus
        }
        if device.isExposureModeSupported(.continuousAutoExposure) {
            device.exposureMode = .continuousAutoExposure
        }
        if device.isWhiteBalanceModeSupported(.continuousAutoWhiteBalance) {
            device.whiteBalanceMode = .continuousAutoWhiteBalance
        }
        device.unlockForConfiguration()
    }

    override func didSwitchCamera(to device: AVCaptureDevice) {
        // Back to the small picture after a front camera that needed a larger one.
        let preset = sessionPreset(for: device)
        if captureSession.sessionPreset != preset && captureSession.canSetSessionPreset(preset) {
            captureSession.sessionPreset = preset
        }
        configureCaptureDevice(device)
    }

    override func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        if webRTCClient != nil {
            streamQueue.async { webRTCClient.captureCurrentFrame(sampleBuffer: sampleBuffer) }
        }
        // Frames that arrive while one is processed are dropped.
        if !beginFrame() { return }
        // The camera in use, not the saved choice: without a front camera the back one is used.
        let front = (connection.inputPorts.first?.input as? AVCaptureDeviceInput)?.device.position == .front
        processingQueue.async { [weak self] in
            self?.processFrame(pixelBuffer, front: front)
            self?.endFrame()
        }
    }

    private func beginFrame() -> Bool {
        stateLock.lock()
        defer { stateLock.unlock() }
        if frameBusy { return false }
        frameBusy = true
        return true
    }

    private func endFrame() {
        stateLock.lock()
        frameBusy = false
        stateLock.unlock()
    }

    private func processFrame(_ pixelBuffer: CVPixelBuffer, front: Bool) {
        let start = LineFollowerFragment.nowMs()
        if start - lastProcessedMs < 1000 / LineFollowerFragment.maxFps - 3 { return }
        guard let frame = pipeline.process(pixelBuffer) else { return }
        timing.recordFrame(startMs: start, doneMs: LineFollowerFragment.nowMs())
        controller.onCameraReady()
        drive(frame.position, nowMs: start)
        lastProcessedMs = start
        // After the motor command, so drawing never delays the robot.
        publish(frame, path: pipeline.path(of: frame), front: front)
    }

    // MARK: - Drive loop

    private func drive(_ position: Double, nowMs: Int64) {
        let tooSlow = timing.fps > 0 && timing.fps < LineFollowerFragment.minFps
        driveLock.lock()
        let before = controller.state
        checkLowFps(tooSlow: before.isRunning && tooSlow, nowMs: nowMs)
        let command = controller.onFrame(position: position, speed: tooSlow ? 0 : runSpeed, nowMs: nowMs)
        let after = controller.state
        if after.isRunning {
            if limiter.shouldSend(left: command.getLeft(), right: command.getRight(), nowMs: nowMs) {
                sendMotor(command)
            }
        } else if before.isRunning {
            sendStop()
        }
        driveLock.unlock()
        if before != after { updateStateUi() }
    }

    // Caller holds driveLock.
    private func checkLowFps(tooSlow: Bool, nowMs: Int64) {
        if !tooSlow {
            lowFpsSinceMs = 0
        } else if lowFpsSinceMs == 0 {
            lowFpsSinceMs = nowMs
        } else if nowMs - lowFpsSinceMs >= LineFollowerFragment.lowFpsStopMs {
            controller.stop(.lowFps)
        }
    }

    // MARK: - Screen updates

    private func publish(_ frame: LineFramePipeline.Frame, path: [CGPoint], front: Bool) {
        let info = infoTexts(frame)
        DispatchQueue.main.async { [weak self] in
            guard let self = self, self.isViewLoaded else { return }
            self.updateOverlay(frame, path: path, front: front)
            if let info = info { self.panel.setInfo(info) }
        }
    }

    // At most every 500 ms, so the numbers can be read.
    private func infoTexts(_ frame: LineFramePipeline.Frame) -> LineFollowerSettingsView.Info? {
        let now = LineFollowerFragment.nowMs()
        if now - lastUiUpdateMs < LineFollowerFragment.uiUpdateIntervalMs { return nil }
        lastUiUpdateMs = now
        return LineFollowerSettingsView.Info(speed: String(format: "%.0f fps", timing.fps),
                                             coverage: String(format: "%.0f%%", frame.coverage * 100),
                                             latency: String(format: "%.0f ms", timing.latencyMs),
                                             resolution: "\(frame.width)x\(frame.height)")
    }

    private func updateOverlay(_ frame: LineFramePipeline.Frame, path: [CGPoint], front: Bool) {
        let state = controller.state
        let mapper = PreviewMapper(viewWidth: Int(overlay.bounds.width), viewHeight: Int(overlay.bounds.height),
                                   imageWidth: frame.width, imageHeight: frame.height, fitStart: false, mirrored: front, fill: true)
        overlay.update(path: path, mapper: mapper, imageWidth: frame.width, imageHeight: frame.height,
                       status: calibrating ? "" : stateText(state), statusColor: LineFollowerFragment.stateColor(state))
    }

    private func updateStateUi() {
        DispatchQueue.main.async { [weak self] in
            guard let self = self, self.isViewLoaded else { return }
            let running = self.controller.state.isRunning
            self.panel.setRunning(running)
            // Not after leaving the screen.
            self.gameController.modesLocked = running && self.watchdog != nil
        }
    }

    // State name, plus why it stopped; shown on the camera view.
    private func stateText(_ state: LineFollowerState) -> String {
        var text = LineFollowerFragment.stateLabel(state)
        let reason = controller.stopReason
        if (state == .stopped || state == .error) && reason != .none {
            text += " · " + LineFollowerFragment.reasonLabel(reason)
        }
        return text
    }

    private static func stateLabel(_ state: LineFollowerState) -> String {
        switch state {
        case .ready: return Strings.lineFollowerStateReady
        case .tracking: return Strings.lineFollowerStateTracking
        case .searching: return Strings.lineFollowerStateSearching
        case .stopped: return Strings.lineFollowerStateStopped
        case .error: return Strings.lineFollowerStateError
        case .idle: return Strings.lineFollowerStateIdle
        }
    }

    private static func reasonLabel(_ reason: LineFollowerState.StopReason) -> String {
        switch reason {
        case .paused: return Strings.lineFollowerReasonPaused
        case .lineEnded: return Strings.lineFollowerReasonLineEnded
        case .cameraStalled: return Strings.lineFollowerReasonCamera
        case .connectionLost: return Strings.lineFollowerReasonConnection
        case .lowFps: return Strings.lineFollowerReasonLowFps
        case .manualOverride: return Strings.lineFollowerReasonManual
        case .error: return Strings.lineFollowerReasonError
        case .none, .user: return Strings.lineFollowerReasonUser
        }
    }

    private static func stateColor(_ state: LineFollowerState) -> UIColor {
        switch state {
        case .tracking: return UIColor(red: 46.0 / 255, green: 125.0 / 255, blue: 50.0 / 255, alpha: 200.0 / 255)
        case .searching: return UIColor(red: 239.0 / 255, green: 108.0 / 255, blue: 0, alpha: 200.0 / 255)
        case .error: return UIColor(red: 198.0 / 255, green: 40.0 / 255, blue: 40.0 / 255, alpha: 200.0 / 255)
        default: return UIColor(red: 69.0 / 255, green: 90.0 / 255, blue: 100.0 / 255, alpha: 200.0 / 255)
        }
    }

    private func showHint(_ text: String, seconds: TimeInterval = 2) {
        let label = ToastLabel()
        label.text = text
        label.textColor = .white
        label.backgroundColor = UIColor(white: 0, alpha: 0.75)
        label.font = .systemFont(ofSize: 14)
        label.textAlignment = .center
        label.numberOfLines = 0
        label.textInsets = UIEdgeInsets(top: 8, left: 12, bottom: 8, right: 12)
        label.layer.cornerRadius = 8
        label.clipsToBounds = true
        label.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(label)
        NSLayoutConstraint.activate([
            label.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            label.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 56),
            label.widthAnchor.constraint(lessThanOrEqualTo: view.widthAnchor, constant: -32)
        ])
        UIView.animate(withDuration: 0.3, delay: seconds, options: [], animations: { label.alpha = 0 }) { _ in label.removeFromSuperview() }
    }

    // MARK: - Controller

    // Moving the sticks while the robot follows takes over; other commands are dropped. Main thread.
    private func allowManualDrive(_ control: Control) -> Bool {
        if !controller.state.isRunning { return true }
        let most = max(abs(control.getLeft()), abs(control.getRight()))
        if most <= LineFollowerFragment.manualOverrideMin { return false }
        stopRobot(.manualOverride)
        return true
    }

    /// Drive commands from the controller app.
    @objc private func updateDataFromControllerApp(_ notification: Notification) {
        if gameController.selectedControlMode == ControlMode.GAMEPAD { return }
        guard let command = notification.object as? String else { return }
        let right = Float(Double(command.slice(from: "r:", to: ", ") ?? "0.0") ?? 0.0)
        let left = Float(Double(command.slice(from: "l:", to: "}}") ?? "0.0") ?? 0.0)
        let control = Control(left: left, right: right)
        DispatchQueue.main.async { [weak self] in
            guard let self = self, self.allowManualDrive(control) else { return }
            self.gameController.sendControlFromPhoneController(control: control)
        }
    }

    /// Light, speed and network buttons of the controller app.
    @objc private func updateLightsCommandFromControllerApp(_ notification: Notification) {
        if gameController.selectedControlMode == ControlMode.GAMEPAD { return }
        guard let command = notification.object as? String else { return }
        let name = command
            .replacingOccurrences(of: "{", with: "")
            .replacingOccurrences(of: "}", with: "")
            .replacingOccurrences(of: "command:", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        switch name {
        case "INDICATOR_LEFT": webSocketMsgHandler.indicatorLeft()
        case "INDICATOR_RIGHT": webSocketMsgHandler.indicatorRight()
        case "INDICATOR_STOP": webSocketMsgHandler.cancelIndicator()
        case "SPEED_DOWN": webSocketMsgHandler.speedDown()
        case "SPEED_UP": webSocketMsgHandler.speedUp()
        case "DRIVE_MODE": webSocketMsgHandler.driveMode()
        case "NETWORK": toggleRun()
        default: break
        }
    }

    // MARK: - Navigation and notifications

    private func openBluetoothSettings() {
        guard let next = storyboard?.instantiateViewController(withIdentifier: Strings.bluetoothScreen) else { return }
        navigationController?.pushViewController(next, animated: true)
    }

    @objc private func back(sender: UIBarButtonItem) {
        navigationController?.popViewController(animated: true)
    }

    @objc private func bluetoothChanged() {
        DispatchQueue.main.async { [weak self] in
            self?.panel.setBluetoothConnected(isBluetoothConnected)
        }
    }

    // MARK: - Shared state

    private var lastProcessedMs: Int64 {
        get {
            stateLock.lock()
            defer { stateLock.unlock() }
            return processedMs
        }
        set {
            stateLock.lock()
            processedMs = newValue
            stateLock.unlock()
        }
    }

    private static func nowMs() -> Int64 {
        Int64(ProcessInfo.processInfo.systemUptime * 1000)
    }
}
