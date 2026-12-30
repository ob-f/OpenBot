package org.openbot.app.robot.lineFollower;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageProxy;
import androidx.navigation.Navigation;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.openbot.app.robot.R;
import org.openbot.app.robot.common.CameraFragment;
import org.openbot.app.robot.databinding.FragmentLineFollowerBinding;
import org.openbot.app.robot.env.ImageUtils;
import org.openbot.app.robot.lineFollower.LineFollowerState.StopReason;
import org.openbot.app.robot.utils.Constants;
import org.openbot.app.robot.utils.Enums;
import org.openbot.app.robot.utils.PermissionUtils;
import org.openbot.app.robot.vehicle.Control;

public class LineFollowerFragment extends CameraFragment {
  // Largest motor command of the robot.
  private static final double FULL_POWER = 255;
  // Portrait order; CameraFragment swaps it in landscape.
  private static final Size ANALYSIS_SIZE = new Size(180, 320);
  private static final long UI_UPDATE_INTERVAL_MS = 500;
  // Yellow: the pop-up always starts with it.
  private static final int[] DEFAULT_CUSTOM_RGB = {255, 255, 0};
  private static final long WATCHDOG_INTERVAL_MS = 100;
  // Slower than this for LOW_FPS_STOP_MS stops the robot.
  private static final double MIN_FPS = 5;
  private static final long LOW_FPS_STOP_MS = 1000;
  // Faster frames are skipped to save battery.
  private static final int MAX_FPS = 30;
  // Controller drive input above this takes over.
  private static final float MANUAL_OVERRIDE_MIN = 0.05f;

  private FragmentLineFollowerBinding binding;
  private final Handler mainHandler = new Handler(Looper.getMainLooper());

  // UI thread state.
  private LineFollowerSettings settings;
  private boolean calibrating;
  // Colour of the line tapped while calibrating; null until then.
  private Integer lineSample;

  // Handed from the UI thread to the camera thread.
  private final AtomicReference<HsvRange> pendingRange = new AtomicReference<>();
  private volatile boolean resetDetectorRequested;
  private volatile int imageWidth;
  private volatile int imageHeight;
  private volatile long lastProcessedMs;

  // State changes and motor commands run under driveLock.
  private final Object driveLock = new Object();
  private final LineFollowerController controller = new LineFollowerController();
  private final MotorCommandLimiter limiter = new MotorCommandLimiter();
  // Forward speed of this run, as a share of full power.
  private double runSpeed;

  // Camera thread state, guarded by frameLock.
  private final Object frameLock = new Object();
  private boolean viewDestroyed;
  private final LineFrame frame = new LineFrame();
  private final LineDetector detector = new LineDetector();
  private double avgFrameIntervalMs;
  // Time to find the line in one picture.
  private double avgLatencyMs;
  private double coverage;
  private long lastFrameTimeMs;
  private long lowFpsSinceMs;
  private long lastUiUpdateMs;

  @Override
  public View onCreateView(
      @NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
    binding = FragmentLineFollowerBinding.inflate(inflater, container, false);
    return inflateFragment(binding, inflater, container);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    // The view is created again after the USB or Bluetooth screen.
    synchronized (frameLock) {
      viewDestroyed = false;
    }
    setupConnectionToggles();

    settings = preferencesManager.getLineFollowerSettings();
    setupDriveUi();
    setupSettingsUi();
    pushSettings();
    updateStateUi();

    BottomSheetBehavior.from(binding.lineFollowerBottomSheet)
        .setState(BottomSheetBehavior.STATE_EXPANDED);
    setAnalyserResolution(ANALYSIS_SIZE);
  }

  private void setupConnectionToggles() {
    boolean usb = vehicle.getConnectionType().equals("USB");
    binding.usbToggle.setVisibility(usb ? View.VISIBLE : View.GONE);
    binding.bleToggle.setVisibility(usb ? View.GONE : View.VISIBLE);
    binding.usbToggle.setChecked(vehicle.isUsbConnected());
    binding.bleToggle.setChecked(vehicle.bleConnected());
    binding.cameraToggle.setOnClickListener(v -> toggleCamera());
    mViewModel
        .getUsbStatus()
        .observe(getViewLifecycleOwner(), status -> binding.usbToggle.setChecked(status));
    binding.usbToggle.setOnClickListener(
        v -> {
          binding.usbToggle.setChecked(vehicle.isUsbConnected());
          Navigation.findNavController(requireView()).navigate(R.id.open_usb_fragment);
        });
    binding.bleToggle.setOnClickListener(
        v -> {
          binding.bleToggle.setChecked(vehicle.bleConnected());
          Navigation.findNavController(requireView()).navigate(R.id.open_bluetooth_fragment);
        });
  }

  private void setupDriveUi() {
    // Like Auto Mode on Object Tracking: on starts, off stops.
    binding.autoSwitch.setOnClickListener(
        v -> {
          if (binding.autoSwitch.isChecked()) startRobot();
          else stopRobot(StopReason.USER);
        });

    binding.controllerContainer.speedInfo.setText(getString(R.string.speedInfo, "---,---"));
    setSpeedMode(Enums.SpeedMode.getByID(preferencesManager.getSpeedMode()));
    // Also sets the drive mode.
    setControlMode(Enums.ControlMode.getByID(preferencesManager.getControlMode()));
    binding.controllerContainer.controlMode.setOnClickListener(
        v -> {
          Enums.ControlMode mode = Enums.ControlMode.getByID(preferencesManager.getControlMode());
          if (mode != null) setControlMode(Enums.switchControlMode(mode));
        });
    binding.controllerContainer.driveMode.setOnClickListener(v -> switchDriveMode());
    binding.controllerContainer.speedMode.setOnClickListener(
        v -> changeSpeed(Enums.Direction.CYCLIC));
  }

  private void switchDriveMode() {
    // Locked during a run, like the buttons on the screen.
    if (controller.getState().isRunning()) return;
    Enums.DriveMode mode = Enums.switchDriveMode(vehicle.getDriveMode());
    preferencesManager.setDriveMode(mode.getValue());
    setDriveMode(mode);
  }

  private void changeSpeed(Enums.Direction direction) {
    // A run needs the full motor range for turning.
    if (controller.getState().isRunning()) return;
    setSpeedMode(
        Enums.toggleSpeed(
            direction.getValue(), Enums.SpeedMode.getByID(preferencesManager.getSpeedMode())));
  }

  private void setSpeedMode(Enums.SpeedMode speedMode) {
    if (speedMode == null) return;
    switch (speedMode) {
      case SLOW:
        binding.controllerContainer.speedMode.setImageResource(R.drawable.ic_speed_low);
        break;
      case NORMAL:
        binding.controllerContainer.speedMode.setImageResource(R.drawable.ic_speed_medium);
        break;
      case FAST:
        binding.controllerContainer.speedMode.setImageResource(R.drawable.ic_speed_high);
        break;
    }
    preferencesManager.setSpeedMode(speedMode.getValue());
    vehicle.setSpeedMultiplier(speedMode.getValue());
  }

  private void setControlMode(Enums.ControlMode controlMode) {
    if (controlMode == null) return;
    preferencesManager.setControlMode(controlMode.getValue());
    switch (controlMode) {
      case GAMEPAD:
        binding.controllerContainer.controlMode.setImageResource(R.drawable.ic_controller);
        phoneController.disconnect();
        setDriveMode(Enums.DriveMode.getByID(preferencesManager.getDriveMode()));
        break;
      case PHONE:
        binding.controllerContainer.controlMode.setImageResource(R.drawable.ic_phone);
        if (hasControllerPermissions()) phoneController.connect(requireContext());
        // The phone and web controllers support one drive mode each.
        setDriveMode(Enums.DriveMode.DUAL);
        break;
      case WEBSERVER:
        binding.controllerContainer.controlMode.setImageResource(R.drawable.ic_server);
        if (hasControllerPermissions()) phoneController.connectWebServer();
        setDriveMode(Enums.DriveMode.GAME);
        break;
    }
    updateStateUi();
  }

  // Asks for them when missing.
  private boolean hasControllerPermissions() {
    if (PermissionUtils.hasControllerPermissions(requireActivity())) return true;
    requestPermissionLauncher.launch(Constants.PERMISSIONS_CONTROLLER);
    return false;
  }

  private void setDriveMode(Enums.DriveMode driveMode) {
    if (driveMode == null) return;
    switch (driveMode) {
      case DUAL:
        binding.controllerContainer.driveMode.setImageResource(R.drawable.ic_dual);
        break;
      case GAME:
        binding.controllerContainer.driveMode.setImageResource(R.drawable.ic_game);
        break;
      case JOYSTICK:
        binding.controllerContainer.driveMode.setImageResource(R.drawable.ic_joystick);
        break;
    }
    vehicle.setDriveMode(driveMode);
  }

  private boolean isConnected() {
    return vehicle.isUsbConnected() || vehicle.bleConnected();
  }

  private void startRobot() {
    stopCalibration();
    if (!isConnected()) {
      toast(R.string.line_follower_connect_first);
      updateStateUi();
      return;
    }
    resetDetectorRequested = true;
    boolean started;
    synchronized (driveLock) {
      limiter.reset();
      limiter.setIntervalMs(
          vehicle.isUsbConnected()
              ? MotorCommandLimiter.USB_INTERVAL_MS
              : MotorCommandLimiter.BLUETOOTH_INTERVAL_MS);
      lowFpsSinceMs = 0;
      controller.setCarSteering("RC_CAR".equals(vehicle.getVehicleType()));
      started = controller.start();
      if (started) {
        runSpeed = preferencesManager.getSpeedMode() / FULL_POWER;
        // The slow mode would leave too little power to turn.
        vehicle.setSpeedMultiplier((int) FULL_POWER);
      }
    }
    if (!started) {
      toast(R.string.line_follower_camera_not_ready);
      updateStateUi();
      return;
    }
    emitNetworkStatus(true);
    updateStateUi();
    // The open panel hides the line; Auto Mode stays in reach to stop.
    BottomSheetBehavior.from(binding.lineFollowerBottomSheet)
        .setState(BottomSheetBehavior.STATE_COLLAPSED);
  }

  /** Stops on the UI thread; override leaves the motors to the controller. */
  private void stopRobot(StopReason reason) {
    boolean wasRunning;
    synchronized (driveLock) {
      wasRunning = controller.getState().isRunning();
      controller.stop(reason);
      if (reason != StopReason.MANUAL_OVERRIDE) sendStop();
      else vehicle.setSpeedMultiplier(preferencesManager.getSpeedMode());
    }
    if (wasRunning) emitNetworkStatus(false);
    updateStateUi();
  }

  // Caller holds driveLock.
  private void sendStop() {
    limiter.reset();
    vehicle.setSpeedMultiplier(preferencesManager.getSpeedMode());
    vehicle.setControl(0, 0);
    showMotorValues();
  }

  private void showMotorValues() {
    float left = vehicle.getLeftSpeed();
    float right = vehicle.getRightSpeed();
    postToUi(
        () ->
            binding.controllerContainer.controlInfo.setText(
                String.format(Locale.US, "%.0f,%.0f", left, right)));
  }

  @Override
  protected void handleNetworkCommand() {
    mainHandler.post(
        () -> {
          if (controller.getState().isRunning()) stopRobot(StopReason.USER);
          else startRobot();
        });
  }

  @Override
  protected boolean isNetworkModeEnabled() {
    return controller.getState().isRunning();
  }

  @Override
  protected void processControllerKeyData(String command) {
    switch (command) {
      case Constants.CMD_DRIVE:
        onManualDrive();
        break;
      case Constants.CMD_DRIVE_MODE:
        switchDriveMode();
        break;
      case Constants.CMD_SPEED_DOWN:
        changeSpeed(Enums.Direction.DOWN);
        break;
      case Constants.CMD_SPEED_UP:
        changeSpeed(Enums.Direction.UP);
        break;
    }
  }

  private void onManualDrive() {
    showMotorValues();
    Control c = vehicle.getControl();
    boolean moving =
        c != null
            && (Math.abs(c.getLeft()) > MANUAL_OVERRIDE_MIN
                || Math.abs(c.getRight()) > MANUAL_OVERRIDE_MIN);
    if (moving && controller.getState().isRunning()) {
      stopRobot(StopReason.MANUAL_OVERRIDE);
      // Again, now at the chosen speed.
      vehicle.setControl(c);
      showMotorValues();
    }
  }

  @Override
  protected void processUSBData(String data) {
    binding.controllerContainer.speedInfo.setText(
        getString(
            R.string.speedInfo,
            String.format(
                Locale.US, "%3.0f,%3.0f", vehicle.getLeftWheelRpm(), vehicle.getRightWheelRpm())));
  }

  private final Runnable watchdog =
      new Runnable() {
        @Override
        public void run() {
          if (binding == null || !isAdded()) return;
          boolean stopped;
          synchronized (driveLock) {
            stopped =
                controller.check(SystemClock.elapsedRealtime(), lastProcessedMs, isConnected());
            if (stopped) sendStop();
          }
          if (stopped) {
            emitNetworkStatus(false);
            updateStateUi();
          }
          mainHandler.postDelayed(this, WATCHDOG_INTERVAL_MS);
        }
      };

  private void updateStateUi() {
    if (binding == null) return;
    LineFollowerState state = controller.getState();
    // Also flips back when the robot stops by itself or cannot start.
    binding.autoSwitch.setChecked(state.isRunning());
    // Switching camera mid-drive would stop the robot, so only when stopped.
    setButtonEnabled(binding.cameraToggle, !state.isRunning());
    setButtonEnabled(binding.calibrate, !state.isRunning());
    setButtonEnabled(binding.controllerContainer.controlMode, !state.isRunning());
    setButtonEnabled(binding.controllerContainer.speedMode, !state.isRunning());
    boolean gamepad = preferencesManager.getControlMode() == Enums.ControlMode.GAMEPAD.getValue();
    setButtonEnabled(binding.controllerContainer.driveMode, gamepad && !state.isRunning());
  }

  // State name, plus why it stopped; shown on the camera view.
  private String stateText(LineFollowerState state) {
    String text = getString(stateLabel(state));
    StopReason reason = controller.getStopReason();
    if ((state == LineFollowerState.STOPPED || state == LineFollowerState.ERROR)
        && reason != StopReason.NONE) {
      text += " · " + getString(reasonLabel(reason));
    }
    return text;
  }

  // Round buttons do not grey out, so fade them when disabled.
  private static void setButtonEnabled(View button, boolean enabled) {
    button.setEnabled(enabled);
    button.setAlpha(enabled ? 1f : 0.4f);
  }

  private static int stateLabel(LineFollowerState state) {
    switch (state) {
      case READY:
        return R.string.line_follower_state_ready;
      case TRACKING:
        return R.string.line_follower_state_tracking;
      case SEARCHING:
        return R.string.line_follower_state_searching;
      case STOPPED:
        return R.string.line_follower_state_stopped;
      case ERROR:
        return R.string.line_follower_state_error;
      default:
        return R.string.line_follower_state_idle;
    }
  }

  private static int reasonLabel(StopReason reason) {
    switch (reason) {
      case PAUSED:
        return R.string.line_follower_reason_paused;
      case LINE_ENDED:
        return R.string.line_follower_reason_line_ended;
      case CAMERA_STALLED:
        return R.string.line_follower_reason_camera;
      case CONNECTION_LOST:
        return R.string.line_follower_reason_connection;
      case LOW_FPS:
        return R.string.line_follower_reason_low_fps;
      case MANUAL_OVERRIDE:
        return R.string.line_follower_reason_manual;
      case ERROR:
        return R.string.line_follower_reason_error;
      default:
        return R.string.line_follower_reason_user;
    }
  }

  private static int stateColor(LineFollowerState state) {
    switch (state) {
      case TRACKING:
        return Color.argb(200, 46, 125, 50);
      case SEARCHING:
        return Color.argb(200, 239, 108, 0);
      case ERROR:
        return Color.argb(200, 198, 40, 40);
      default:
        return Color.argb(200, 69, 90, 100);
    }
  }

  private void setupSettingsUi() {
    ArrayAdapter<CharSequence> colours =
        new ArrayAdapter<>(
            requireContext(),
            R.layout.item_line_follower_colour,
            getResources().getTextArray(R.array.line_follower_colours));
    colours.setDropDownViewResource(android.R.layout.simple_dropdown_item_1line);
    binding.colourSpinner.setAdapter(colours);
    binding.colourSpinner.setSelection(settings.preset.ordinal(), false);
    updateColourBar();
    onSelected(
        binding.colourSpinner,
        position -> {
          ColorPreset preset = ColorPreset.values()[position];
          if (preset == settings.preset) return;
          stopCalibration();
          if (preset == ColorPreset.CUSTOM) {
            showRgbDialog();
            return;
          }
          settings.preset = preset;
          updateColourBar();
          pushSettings();
        });
    // Custom again reopens the colour pop-up.
    binding.colourSpinner.setOnReselectedListener(
        position -> {
          if (position != ColorPreset.CUSTOM.ordinal()) return;
          stopCalibration();
          showRgbDialog();
        });
    binding.calibrate.setOnClickListener(v -> startCalibration());
    binding.calibrateCancel.setOnClickListener(
        v -> {
          stopCalibration();
          BottomSheetBehavior.from(binding.lineFollowerBottomSheet)
              .setState(BottomSheetBehavior.STATE_EXPANDED);
        });
  }

  // The user taps the line, then the floor.
  private void startCalibration() {
    if (controller.getState() == LineFollowerState.IDLE) {
      toast(R.string.line_follower_camera_not_ready);
      return;
    }
    calibrating = true;
    askForLine(R.string.line_follower_calibrate_tap_line);
    binding.calibrateCard.setVisibility(View.VISIBLE);
    binding.lineOverlay.setOnTapListener(this::onCalibrationTap);
    BottomSheetBehavior.from(binding.lineFollowerBottomSheet)
        .setState(BottomSheetBehavior.STATE_COLLAPSED);
  }

  private void askForLine(int text) {
    lineSample = null;
    binding.lineOverlay.clearTapMark();
    binding.calibrateText.setText(text);
  }

  private void stopCalibration() {
    if (!calibrating) return;
    calibrating = false;
    binding.lineOverlay.setOnTapListener(null);
    binding.lineOverlay.clearTapMark();
    binding.calibrateCard.setVisibility(View.GONE);
  }

  private void onCalibrationTap(float x, float y) {
    PreviewMapper mapper = previewMapper();
    if (mapper == null) return;
    float[] point = mapper.viewToImage(x, y);
    Integer sample;
    synchronized (frameLock) {
      sample = frame.colourAt(Math.round(point[0]), Math.round(point[1]));
    }
    // Beside the picture.
    if (sample == null) return;
    if (lineSample == null) {
      lineSample = sample;
      binding.lineOverlay.showTapMark(x, y);
      binding.calibrateText.setText(R.string.line_follower_calibrate_tap_floor);
      return;
    }
    HsvRange range = LineCalibration.between(lineSample, sample);
    if (range == null) {
      askForLine(R.string.line_follower_calibrate_too_alike);
      return;
    }
    settings.calibrated.put(settings.preset, range);
    pushSettings();
    // The panel stays down, so the user sees the result.
    stopCalibration();
    Toast.makeText(requireContext(), R.string.line_follower_calibrate_done, Toast.LENGTH_LONG)
        .show();
  }

  // Both samples must come from the same camera.
  @Override
  public void toggleCamera() {
    stopCalibration();
    super.toggleCamera();
  }

  private PreviewMapper previewMapper() {
    if (imageWidth == 0 || imageHeight == 0) return null;
    boolean fitStart = ImageUtils.getScreenOrientation(requireActivity()) % 180 != 90;
    boolean mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT;
    return new PreviewMapper(
        binding.lineOverlay.getWidth(),
        binding.lineOverlay.getHeight(),
        imageWidth,
        imageHeight,
        fitStart,
        mirrored);
  }

  // Pop-up to pick the custom colour by picker or R, G, B (0-255).
  private void showRgbDialog() {
    Context context = requireContext();
    int pad = Math.round(16 * getResources().getDisplayMetrics().density);
    GradientDrawable swatch = new GradientDrawable();
    swatch.setCornerRadius(pad / 2f);
    swatch.setStroke(Math.max(1, pad / 16), 0x33000000);
    View preview = new View(context);
    preview.setBackground(swatch);
    ColorPickerView picker = new ColorPickerView(context);
    LinearLayout fields = new LinearLayout(context);
    EditText[] inputs = addRgbInputs(fields, pad);
    LinearLayout layout = arrangeRgbViews(preview, picker, fields, pad);
    Runnable update =
        () -> swatch.setColor(Color.rgb(rgb(inputs[0]), rgb(inputs[1]), rgb(inputs[2])));
    boolean[] fromPicker = {false};
    for (EditText input : inputs) {
      input.addTextChangedListener(
          new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence t, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable e) {
              update.run();
              if (!fromPicker[0])
                picker.setColor(Color.rgb(rgb(inputs[0]), rgb(inputs[1]), rgb(inputs[2])));
            }
          });
    }
    // Moving the picker fills the R, G, B boxes.
    picker.setOnColorChangedListener(
        color -> {
          fromPicker[0] = true;
          inputs[0].setText(String.valueOf(Color.red(color)));
          inputs[1].setText(String.valueOf(Color.green(color)));
          inputs[2].setText(String.valueOf(Color.blue(color)));
          fromPicker[0] = false;
        });
    update.run();
    picker.setColor(Color.rgb(DEFAULT_CUSTOM_RGB[0], DEFAULT_CUSTOM_RGB[1], DEFAULT_CUSTOM_RGB[2]));
    new AlertDialog.Builder(context)
        .setTitle(R.string.line_follower_custom_title)
        .setView(layout)
        .setPositiveButton(
            android.R.string.ok,
            (d, w) -> {
              settings.setCustomRgb(rgb(inputs[0]), rgb(inputs[1]), rgb(inputs[2]));
              settings.preset = ColorPreset.CUSTOM;
              updateColourBar();
              pushSettings();
            })
        .setNegativeButton(android.R.string.cancel, null)
        // Cancel keeps the earlier colour.
        .setOnDismissListener(
            d -> binding.colourSpinner.setSelection(settings.preset.ordinal(), false))
        .show();
  }

  private EditText[] addRgbInputs(LinearLayout fields, int pad) {
    int[] hints = {
      R.string.line_follower_red, R.string.line_follower_green, R.string.line_follower_blue
    };
    EditText[] inputs = new EditText[3];
    for (int i = 0; i < inputs.length; i++) {
      EditText input = new EditText(fields.getContext());
      input.setInputType(InputType.TYPE_CLASS_NUMBER);
      input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(3)});
      input.setHint(hints[i]);
      input.setGravity(Gravity.CENTER);
      input.setText(String.valueOf(DEFAULT_CUSTOM_RGB[i]));
      LinearLayout.LayoutParams params =
          new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
      params.setMargins(pad / 4, 0, pad / 4, 0);
      fields.addView(input, params);
      inputs[i] = input;
    }
    return inputs;
  }

  // Landscape puts the picker beside the rest on a short screen.
  private LinearLayout arrangeRgbViews(View preview, ColorPickerView picker, View fields, int pad) {
    Context context = requireContext();
    LinearLayout layout = new LinearLayout(context);
    layout.setPadding(pad, pad, pad, pad / 2);
    boolean landscape =
        getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    if (landscape) {
      LinearLayout side = new LinearLayout(context);
      side.setOrientation(LinearLayout.VERTICAL);
      side.setGravity(Gravity.CENTER_VERTICAL);
      side.addView(preview, fullWidth(pad * 3, 0));
      side.addView(fields, fullWidth(LinearLayout.LayoutParams.WRAP_CONTENT, pad / 2));
      int pickerWidth = Math.round(200 * getResources().getDisplayMetrics().density);
      layout.addView(
          picker,
          new LinearLayout.LayoutParams(pickerWidth, LinearLayout.LayoutParams.WRAP_CONTENT));
      LinearLayout.LayoutParams sideParams =
          new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
      sideParams.setMarginStart(pad);
      layout.addView(side, sideParams);
    } else {
      layout.setOrientation(LinearLayout.VERTICAL);
      layout.addView(preview, fullWidth(pad * 3, 0));
      layout.addView(picker, fullWidth(LinearLayout.LayoutParams.WRAP_CONTENT, pad / 2));
      layout.addView(fields, fullWidth(LinearLayout.LayoutParams.WRAP_CONTENT, pad / 2));
    }
    return layout;
  }

  private static LinearLayout.LayoutParams fullWidth(int height, int topMargin) {
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height);
    params.topMargin = topMargin;
    return params;
  }

  // Number from a field, kept in 0-255; empty counts as 0.
  private static int rgb(EditText input) {
    try {
      return Math.max(0, Math.min(255, Integer.parseInt(input.getText().toString())));
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  // Bar in the chosen line colour.
  private void updateColourBar() {
    float density = getResources().getDisplayMetrics().density;
    GradientDrawable bar = new GradientDrawable();
    bar.setCornerRadius(4 * density);
    // A white line colour must show on the white panel.
    bar.setStroke(Math.max(1, Math.round(density)), Color.GRAY);
    bar.setColor(displayColour(settings.preset));
    binding.colourBar.setBackground(bar);
  }

  private int displayColour(ColorPreset preset) {
    switch (preset) {
      case WHITE:
        return Color.WHITE;
      case RED:
        return Color.RED;
      case GREEN:
        return Color.rgb(0, 160, 0);
      case BLUE:
        return Color.BLUE;
      case YELLOW:
        return Color.YELLOW;
      case CUSTOM:
        return Color.rgb(settings.red(), settings.green(), settings.blue());
      default:
        return Color.BLACK;
    }
  }

  private void pushSettings() {
    pendingRange.set(settings.activeRange());
    // Every change is kept at once; no Save button.
    preferencesManager.setLineFollowerSettings(settings);
  }

  @Override
  public void onResume() {
    super.onResume();
    binding.bleToggle.setChecked(vehicle.bleConnected());
    mainHandler.removeCallbacks(watchdog);
    mainHandler.post(watchdog);
  }

  @Override
  public void onPause() {
    mainHandler.removeCallbacks(watchdog);
    stopCalibration();
    // Safety: no motor command survives leaving the screen.
    if (controller.getState().isRunning()) {
      stopRobot(StopReason.PAUSED);
    } else {
      synchronized (driveLock) {
        sendStop();
      }
    }
    super.onPause();
  }

  @Override
  public void onDestroyView() {
    mainHandler.removeCallbacksAndMessages(null);
    synchronized (frameLock) {
      viewDestroyed = true;
      // Time away from the screen is not a slow frame.
      lastFrameTimeMs = 0;
    }
    super.onDestroyView();
  }

  @Override
  protected void processFrame(Bitmap image, ImageProxy imageProxy) {
    long now = SystemClock.elapsedRealtime();
    if (now - lastProcessedMs < 1000L / MAX_FPS - 3) return;
    int rotation = imageProxy.getImageInfo().getRotationDegrees();
    double position;
    synchronized (frameLock) {
      // Ignore a late frame after the view is gone.
      if (viewDestroyed) return;
      frame.load(image, rotation);
      imageWidth = frame.width();
      imageHeight = frame.height();
      HsvRange range = pendingRange.getAndSet(null);
      if (range != null) detector.setRange(range);
      if (resetDetectorRequested) {
        resetDetectorRequested = false;
        detector.reset();
      }
      position = detector.findLine(frame.pixels(), imageWidth, imageHeight);
      coverage = detector.coverage();
    }
    updateTiming(now);
    controller.onCameraReady();
    drive(position, now);
    lastProcessedMs = now;
    // After the motor command, so drawing never delays the robot.
    synchronized (frameLock) {
      if (viewDestroyed) return;
      postOverlay(detector.findPath(frame.pixels(), imageWidth, imageHeight, position));
    }
  }

  private void drive(double position, long now) {
    boolean stateChanged;
    synchronized (driveLock) {
      LineFollowerState before = controller.getState();
      boolean tooSlow = avgFrameIntervalMs > 1000 / MIN_FPS;
      if (!before.isRunning() || !tooSlow) lowFpsSinceMs = 0;
      else if (lowFpsSinceMs == 0) lowFpsSinceMs = now;
      else if (now - lowFpsSinceMs >= LOW_FPS_STOP_MS) controller.stop(StopReason.LOW_FPS);
      Control command = controller.onFrame(position, tooSlow ? 0 : runSpeed, now);
      LineFollowerState after = controller.getState();
      if (after.isRunning()) {
        if (limiter.shouldSend(command.getLeft(), command.getRight(), now)) {
          vehicle.setControl(command);
          showMotorValues();
        }
      } else if (before.isRunning()) {
        sendStop();
      }
      stateChanged = before != after;
    }
    if (stateChanged) {
      postToUi(
          () -> {
            if (!controller.getState().isRunning()) emitNetworkStatus(false);
            updateStateUi();
          });
    }
  }

  private void postOverlay(float[] path) {
    int width = imageWidth;
    int height = imageHeight;
    postToUi(
        () -> {
          LineFollowerState state = controller.getState();
          String text = calibrating ? "" : stateText(state);
          binding.lineOverlay.update(path, previewMapper(), width, height, text, stateColor(state));
        });
  }

  private void updateTiming(long start) {
    long now = SystemClock.elapsedRealtime();
    if (lastFrameTimeMs > 0) {
      long interval = start - lastFrameTimeMs;
      avgFrameIntervalMs =
          avgFrameIntervalMs <= 0 ? interval : 0.9 * avgFrameIntervalMs + 0.1 * interval;
    }
    lastFrameTimeMs = start;
    avgLatencyMs = avgLatencyMs <= 0 ? now - start : 0.9 * avgLatencyMs + 0.1 * (now - start);
    if (now - lastUiUpdateMs < UI_UPDATE_INTERVAL_MS) return;
    lastUiUpdateMs = now;
    double fps = avgFrameIntervalMs > 0 ? 1000.0 / avgFrameIntervalMs : 0;
    String speed = String.format(Locale.US, "%.0f fps", fps);
    String latency = String.format(Locale.US, "%.0f ms", avgLatencyMs);
    String covered = String.format(Locale.US, "%.0f%%", coverage * 100);
    String resolution = String.format(Locale.US, "%dx%d", imageWidth, imageHeight);
    postToUi(
        () -> {
          binding.inferenceInfo.setText(speed);
          binding.inputResolution.setText(resolution);
          binding.latencyInfo.setText(latency);
          binding.coverageInfo.setText(covered);
        });
  }

  private void postToUi(Runnable action) {
    View view = getView();
    if (view == null) return;
    view.post(
        () -> {
          if (binding != null && isAdded()) action.run();
        });
  }

  private void toast(int text) {
    Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show();
  }

  private interface IntListener {
    void on(int value);
  }

  private static void onSelected(Spinner spinner, IntListener listener) {
    spinner.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          @Override
          public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
            listener.on(position);
          }

          @Override
          public void onNothingSelected(AdapterView<?> parent) {}
        });
  }
}
