package io.github.mickeygz1313.musequest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * Receives PackageInstaller session results for V5 self-updates.
 * Android/Horizon OS still requires the user to confirm installation;
 * this receiver only forwards that confirmation screen and reports the
 * final status. It cannot silently install anything.
 */
public class UpdateInstallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirm);
                    return;
                } catch (Exception ignored) {}
            }
            Toast.makeText(context,
                    "Update downloaded, but Android could not open the install confirmation.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, "Muse Quest updated. Reopen it if it closed.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        Toast.makeText(context,
                "Update not installed" + (message == null ? "." : ": " + message),
                Toast.LENGTH_LONG).show();
    }
}
