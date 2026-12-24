package org.openbot.app.robot.lineFollower;

import android.content.Context;
import android.util.AttributeSet;
import androidx.appcompat.widget.AppCompatSpinner;

/** Spinner that also reports when the user picks the item that is already selected. */
public class ReselectSpinner extends AppCompatSpinner {
  public interface OnReselectedListener {
    void onReselected(int position);
  }

  private OnReselectedListener reselectedListener;

  public ReselectSpinner(Context context, AttributeSet attrs) {
    super(context, attrs);
  }

  public void setOnReselectedListener(OnReselectedListener listener) {
    reselectedListener = listener;
  }

  // Called by the drop-down list; code uses setSelection(position, false).
  @Override
  public void setSelection(int position) {
    boolean same = position == getSelectedItemPosition();
    super.setSelection(position);
    if (same && reselectedListener != null) reselectedListener.onReselected(position);
  }
}
