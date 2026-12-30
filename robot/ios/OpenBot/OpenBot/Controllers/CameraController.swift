//
// Created by Nitish Yadav on 17/09/22.
//

import Foundation
import AVFoundation
import UIKit

class CameraController: UIViewController, AVCaptureVideoDataOutputSampleBufferDelegate, AVCaptureMetadataOutputObjectsDelegate {
    static let shared: CameraController = CameraController()
    var captureSession: AVCaptureSession!
    var videoOutput: AVCaptureVideoDataOutput!
    var videoPreviewLayer: AVCaptureVideoPreviewLayer!
    let cameraView: UIView = UIView()
    var heightConstraint: NSLayoutConstraint! = nil
    var widthConstraint: NSLayoutConstraint! = nil
    var isTrainingSelected: Bool = true
    var isPreviewSelected: Bool = false
    var widthOfTrainingImage: Float = 256
    var heightOfTrainingImage: Float = 96
    var pixelBuffer: CVPixelBuffer?
    var originalHeight = 0.0
    var originalWidth = 0.0
    private var isInferenceQueueBusy = false
    private let inferenceQueue = DispatchQueue(label: "openbot.cameraController.inferencequeue")
    var previewResolution: Resolutions = .MEDIUM
    var preferencesManager : SharedPreferencesManager = SharedPreferencesManager()

    // Image processing memory pool
    var preAllocatedMemoryPool: CVPixelBufferPool?


    /// Called after the view controller has loaded.
    override func viewDidLoad() {
        super.viewDidLoad()
        NotificationCenter.default.addObserver(self, selector: #selector(updateCameraPreview), name: .updateResolution, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(updateModelResolution), name: .updateModelResolution, object: nil)
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {

        // extract the image buffer from the sample buffer
        let pixelBuffer: CVPixelBuffer? = CMSampleBufferGetImageBuffer(sampleBuffer)
        guard pixelBuffer != nil else {
            debugPrint("unable to get image from sample buffer")
            return
        }
        guard !isInferenceQueueBusy else {
            print("queue is busy")
            return
        }
        if webRTCClient != nil {
            inferenceQueue.async {
                webRTCClient.captureCurrentFrame(sampleBuffer: sampleBuffer)
                self.isInferenceQueueBusy = false
            }
        }
    }

    func getImageOriginalHeight() -> Double {
        originalHeight
    }

    func getImageOriginalWidth() -> Double {
        originalWidth
    }

    /// Initialization routine
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if AVCaptureDevice.authorizationStatus(for: AVMediaType.video) != .authorized {
            checkCameraPermission()
        }
        initializeCamera()

        // Create the pixel buffer pool using the desired format, size, and allocation options
        let allocationOptions = [
            kCVPixelBufferWidthKey: 1920,
            kCVPixelBufferHeightKey: 1920,
            kCVPixelBufferPixelFormatTypeKey: kCVPixelFormatType_32BGRA,
            kCVPixelBufferMetalCompatibilityKey: true,
            kCVPixelBufferIOSurfacePropertiesKey: [:]
        ] as CFDictionary

        var pixelBufferPool: CVPixelBufferPool?
        let status = CVPixelBufferPoolCreate(kCFAllocatorDefault, nil, allocationOptions, &pixelBufferPool)
        if status != kCVReturnSuccess {
            print("Error: could not allocate memory pool!")
        }
        self.preAllocatedMemoryPool = pixelBufferPool
    }

    /// Function that checks whether camera permission is given to OpenBot or not
    func checkCameraPermission() {
        let authStatus = AVCaptureDevice.authorizationStatus(for: AVMediaType.video)
        switch authStatus {
        case .authorized:
            initializeCamera()
        case .notDetermined:
            print("");
        case .restricted:
            createAllowAlert(alertFor: Strings.camera)
        case .denied:
            createAllowAlert(alertFor: Strings.camera)
        @unknown default:
            createAllowAlert(alertFor: Strings.camera)
        }
    }

    /// function to trigger the popup when camera permissions are not allowed.
    func createAllowAlert(alertFor: String) {
        let alert = UIAlertController(
                title: Strings.important,
                message: String(format: Strings.allowPermissionMessageFormat, alertFor),
                preferredStyle: UIAlertController.Style.alert
        )
        alert.addAction(UIAlertAction(title: String(format: Strings.allowButtonFormat, alertFor), style: .cancel, handler: { (alert) -> Void in
            guard let url = URL(string: UIApplication.openSettingsURLString), !url.absoluteString.isEmpty else {
                return
            }
            UIApplication.shared.open(url, options: [:], completionHandler: nil)
        }))
        present(alert, animated: true, completion: nil)
    }

    /// Function to initialise camera view on the screen with back camera with medium quality view feed
    func initializeCamera() {
        if shouldStartCamera() {
            videoOutput = AVCaptureVideoDataOutput()
            captureSession = AVCaptureSession()
            
            guard var backCamera = AVCaptureDevice.default(for: AVMediaType.video)
            else{
                print("Unable to access back camera!")
                return

            }
            if let cameraView = preferencesManager.getCameraSwitch(){
                if cameraView == "front"{
                    if let frontCamera = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front) {
                        backCamera = frontCamera
                    } else {
                        print("Unable to access front camera!");
                    }
                }
            }

            // Picked for the camera in use: a front camera may not support the preferred size.
            captureSession.sessionPreset = sessionPreset(for: backCamera)
            configureCaptureDevice(backCamera)

            do {
                // Set the pixel format to receive
                videoOutput.videoSettings = [String(kCVPixelBufferPixelFormatTypeKey): kCMPixelFormat_32BGRA]

                // Avoid building up a frame backlog by setting alwaysDiscardLateVideoFrames to true
                videoOutput.alwaysDiscardsLateVideoFrames = true

                // Tell videoOutput to send the camera feed image to our ViewController instance on a serial background thread
                videoOutput.setSampleBufferDelegate(self, queue: DispatchQueue(label: "image_processing_queue"))

                // Add videoOutput as part of the capture session
                let input = try AVCaptureDeviceInput(device: backCamera)
                captureSession.usesApplicationAudioSession = true
                if captureSession.canAddInput(input) && captureSession.canAddOutput(videoOutput) {
                    captureSession.addInput(input)
                    captureSession.addOutput(videoOutput)
                    videoOutput.connection(with: .video)?.videoOrientation = .portrait
                    setupLivePreview()
                }
            } catch let error {
                print("Error Unable to initialize back camera:  \(error.localizedDescription)")
            }
        }
    }

    /// function to update the camera resolutions for previews.
    @objc func updateCameraPreview(_ notification: Notification?) {
        previewResolution = notification?.object as! Resolutions
        switch previewResolution {
        case .LOW:
            if captureSession != nil && captureSession.canSetSessionPreset(.hd1920x1080) {
                captureSession?.sessionPreset = .hd1920x1080
            }
        case .MEDIUM:
            if captureSession != nil && captureSession.canSetSessionPreset(.hd4K3840x2160) {
                captureSession?.sessionPreset = .hd4K3840x2160
            }
        case .HIGH:
            if captureSession != nil && captureSession.canSetSessionPreset(.hd4K3840x2160) {
                captureSession?.sessionPreset = .hd4K3840x2160
            }
        }
    }

    /// function to update the selected model image size.
    @objc func updateModelResolution(_ notification: Notification?) {
        if notification != nil {
            let dimensionOfImage = notification?.object as? String
            let indexOfx = dimensionOfImage?.firstIndex(of: "x")
            if let indexOfx = indexOfx {
                widthOfTrainingImage = Float(dimensionOfImage?.prefix(upTo: indexOfx) ?? "256") ?? 256
                let indexAfterX = dimensionOfImage?.index(after: indexOfx)
                if let indexAfterX = indexAfterX {
                    heightOfTrainingImage = Float(dimensionOfImage?.suffix(from: indexAfterX) ?? "96") ?? 96
                }
            }
        }
    }

    /// function to update the image mode
    @objc func updateImageMode(_ notification: Notification?) {
        let value = notification?.object as! NSArray
        if value[0] as! Int == 1 {
        }
    }


    /// Function to create the camera view frame with corner to corner screen without constraints.
    func createCameraView() {
        cameraView.frame.origin = CGPoint(x: 0, y: 0)
        cameraView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(cameraView)
        applyConstraints()
    }

    /// Function to dispatch the camera feed into the screen in portrait mode.
    func setupLivePreview() {
        var orientation: AVCaptureVideoOrientation = .portrait
        switch currentOrientation {
        case .portraitUpsideDown:
            orientation = .portraitUpsideDown
            break
        case .landscapeLeft:
            orientation = .landscapeRight
            break
        case .landscapeRight:
            orientation = .landscapeLeft
            break
        default: break
        }
        videoPreviewLayer = AVCaptureVideoPreviewLayer(session: captureSession)
        videoPreviewLayer.videoGravity = .resizeAspectFill
        videoPreviewLayer.connection?.videoOrientation = orientation
        cameraView.layer.addSublayer(videoPreviewLayer)
        DispatchQueue.global(qos: .userInitiated).async {
            self.captureSession.startRunning()
            DispatchQueue.main.async { [self] in
                self.videoPreviewLayer.frame = cameraView.frame
            }
        }
    }

    /// Function to load the subviews, manage anything on the screen when screen view updates.
    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        widthConstraint?.constant = view.bounds.width
        heightConstraint?.constant = view.bounds.height
        configureVideoOrientation()
    }

    /// Resizes the camera view on rotation.
    override func viewWillTransition(to size: CGSize, with coordinator: UIViewControllerTransitionCoordinator) {
        super.viewWillTransition(to: size, with: coordinator)
        DeviceCurrentOrientation.shared.findDeviceOrientation()
        widthConstraint?.constant = size.width
        heightConstraint?.constant = size.height
    }

    /// Function to apply the constraints on the screen view and also manage the rotation of the camera view
    func applyConstraints() {
        if currentOrientation == .portrait || currentOrientation == .portraitUpsideDown {
            widthConstraint = cameraView.widthAnchor.constraint(equalToConstant: width)
            heightConstraint = cameraView.heightAnchor.constraint(equalToConstant: height)
        } else {
            widthConstraint = cameraView.widthAnchor.constraint(equalToConstant: height)
            heightConstraint = cameraView.heightAnchor.constraint(equalToConstant: width)
        }
        widthConstraint.identifier = "width"
        heightConstraint.identifier = "height"

        NSLayoutConstraint.activate([
            widthConstraint, heightConstraint
        ])
    }

    /// Configure the video(camera output) rotation when screen orientation changes.
    private func configureVideoOrientation() {
        var orientation: AVCaptureVideoOrientation = .portrait
        switch currentOrientation {
        case .portraitUpsideDown:
            orientation = .portraitUpsideDown
        case .landscapeLeft:
            orientation = .landscapeRight
        case .landscapeRight:
            orientation = .landscapeLeft
        default:
            break
        }
        if let previewLayer = videoPreviewLayer, let previewConnection = videoPreviewLayer.connection,
           previewConnection.isVideoOrientationSupported {
            previewLayer.frame = cameraView.frame
            previewConnection.videoOrientation = orientation
            videoOutput.connection(with: .video)?.videoOrientation = orientation
        }
    }

    /// Camera picture size for this screen; 1280x720 unless a screen needs another.
    func preferredSessionPreset() -> AVCaptureSession.Preset {
        .hd1280x720
    }

    /// The preferred picture size if this camera supports it, otherwise 1280x720.
    func sessionPreset(for device: AVCaptureDevice) -> AVCaptureSession.Preset {
        let preferred = preferredSessionPreset()
        if device.supportsSessionPreset(preferred) { return preferred }
        return device.supportsSessionPreset(.hd1280x720) ? .hd1280x720 : .high
    }

    /// Focus and exposure of the camera when the screen opens: adjusted once, then kept.
    func configureCaptureDevice(_ device: AVCaptureDevice) {
        do {
            try device.lockForConfiguration()
            if device.isFocusPointOfInterestSupported {
                device.focusMode = AVCaptureDevice.FocusMode.autoFocus
            }
            if device.isExposurePointOfInterestSupported {
                device.exposureMode = AVCaptureDevice.ExposureMode.autoExpose
            }
            device.unlockForConfiguration()
        } catch {
            print("There was an error focusing the device's camera")
        }
    }

    /// Called after switching between front and back camera; nothing by default.
    func didSwitchCamera(to device: AVCaptureDevice) {
    }

    /// Switch between front camera and back camera
    func switchCameraView() {
        guard let captureSession = captureSession, !captureSession.inputs.isEmpty else { return }
        let currentCameraInput = captureSession.inputs[0]
        guard let currentDeviceInput = currentCameraInput as? AVCaptureDeviceInput else { return }

        let isBackCamera = currentDeviceInput.device.position == .back
        let newPosition: AVCaptureDevice.Position = isBackCamera ? .front : .back
        guard let newCamera = cameraWithPosition(newPosition) else { return }

        if isBackCamera {
            UIView.transition(with: cameraView, duration: 0.5, options: .transitionFlipFromLeft, animations: nil, completion: nil)
            preferencesManager.setCameraSwitch(value: "front");
        } else {
            UIView.transition(with: cameraView, duration: 0.5, options: .transitionFlipFromRight, animations: nil, completion: nil)
            preferencesManager.setCameraSwitch(value: "back");
        }

        // Apply input swap and orientation together so no wrong-orientation frame reaches the web feed
        captureSession.beginConfiguration()
        captureSession.removeInput(currentCameraInput)
        do {
            // Adding a camera that does not support the session's size would throw an exception.
            if !newCamera.supportsSessionPreset(captureSession.sessionPreset) {
                captureSession.sessionPreset = sessionPreset(for: newCamera)
            }
            let newInput = try AVCaptureDeviceInput(device: newCamera)
            guard captureSession.canAddInput(newInput) else {
                captureSession.addInput(currentCameraInput)
                captureSession.commitConfiguration()
                return
            }
            captureSession.addInput(newInput)
            didSwitchCamera(to: newCamera)
            // Re-apply orientation after camera switch as iOS resets it to default on new input
            if let connection = videoOutput.connection(with: .video),
               connection.isVideoOrientationSupported {
                connection.videoOrientation = AVCaptureVideoOrientation(rawValue: currentOrientation.rawValue) ?? .portrait
            }
        } catch {
            print("error: \(error.localizedDescription)")
        }
        captureSession.commitConfiguration()
    }

    /// To set the camera position for switching camera
    ///
    /// - Parameter position: new camera position.
    /// - Returns: device feed.
    func cameraWithPosition(_ position: AVCaptureDevice.Position) -> AVCaptureDevice? {
        let deviceDiscoverySession = AVCaptureDevice.DiscoverySession.init(deviceTypes: [AVCaptureDevice.DeviceType.builtInWideAngleCamera], mediaType: AVMediaType.video, position: AVCaptureDevice.Position.unspecified)
        for device in deviceDiscoverySession.devices {
            if device.position == position {
                return device
            }
        }
        return nil
    }

    /// function to create rectangle made
    func CGRectMake(_ x: CGFloat, _ y: CGFloat, _ width: CGFloat, _ height: CGFloat) -> CGRect {
        CGRect(x: x, y: y, width: width, height: height)
    }

    /// function to stop the camera sessions.
    func stopSession() {
        if (captureSession !== nil) {
            captureSession.stopRunning()
        }
    }

    func shouldStartCamera() -> Bool {
        true
    }
}
