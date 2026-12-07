package su.rbws.rtplayer;

import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;

import com.guichaguri.minimalftp.FTPServer;
import com.guichaguri.minimalftp.impl.NativeFileSystem;
import com.guichaguri.minimalftp.FTPConnection;
import com.guichaguri.minimalftp.api.IUserAuthenticator;
import com.guichaguri.minimalftp.api.IFileSystem;
import java.io.FilterOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

import java.io.File;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Enumeration;

public class FTPDialog extends DialogFragment {

    public enum FTPError {ftpNone, ftpLocalAddress, ftpLocalPort, ftpErrorCustom}

    @NonNull
    @SuppressWarnings("UnnecessaryLocalVariable")
    public static FTPDialog newInstance() {
        FTPDialog dialog = new FTPDialog();

        return dialog;
    }

    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    Button buttonStart, buttonExit;
    TextView StatusTextView, AddressLabel;
    TextView Address1TextView, Address2TextView, Address3TextView;
    EditText PortEditTextNumberSigned;

    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.dialog_ftp, null);

        float value = this.getResources().getDisplayMetrics().density * 500;
        v.setMinimumWidth((int)value);

        buttonStart = v.findViewById(R.id.buttonStart);
        buttonStart.setOnClickListener(buttonclick);
        buttonExit = v.findViewById(R.id.buttonExit);
        buttonExit.setOnClickListener(buttonclick);

        PortEditTextNumberSigned = v.findViewById(R.id.PortEditTextNumberSigned);
        PortEditTextNumberSigned.setText(Integer.toString(RTApplication.getPreferencesData().getFTPPort()));

        StatusTextView = v.findViewById(R.id.StatusTextView);
        Address1TextView = v.findViewById(R.id.Address1TextView);
        Address2TextView = v.findViewById(R.id.Address2TextView);
        Address3TextView = v.findViewById(R.id.Address3TextView);
        AddressLabel = v.findViewById(R.id.AddressLabel);

        ViewStateTexts();

        return v;
    }

    private static final long SESSION_TIMEOUT_MS = 30 * 60 * 1000L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String password;
    private final Runnable expire = () -> {
        stopFTP();
        ViewStateTexts();
    };

    boolean ftpstarted = false;
    FTPError ftperror = FTPError.ftpNone;
    ArrayList<String> localaddresses = new ArrayList<>();

    String ftperrorcustom;

    public void ViewStateTexts() {
        StatusTextView.setText(RTApplication.getContext().getString(R.string.stopped));
        Address2TextView.setText("");
        Address3TextView.setText("");
        if (!ftpstarted) {
            buttonStart.setText(RTApplication.getContext().getString(R.string.start));
            switch (ftperror) {
                case ftpNone:
                    AddressLabel.setText(RTApplication.getContext().getString(R.string.addresses));
                    Address1TextView.setTextColor(RTApplication.getContext().getColor(R.color.FontColor));
                    Address1TextView.setText(RTApplication.getContext().getString(R.string.absent));
                    break;
                case ftpLocalAddress:
                    AddressLabel.setText(RTApplication.getContext().getString(R.string.error));
                    Address1TextView.setTextColor(RTApplication.getContext().getColor(R.color.red));
                    Address1TextView.setText(RTApplication.getContext().getString(R.string.ftp_error_1));
                    break;
                case ftpLocalPort:
                    AddressLabel.setText(RTApplication.getContext().getString(R.string.error));
                    Address1TextView.setTextColor(RTApplication.getContext().getColor(R.color.red));
                    Address1TextView.setText(RTApplication.getContext().getString(R.string.ftp_error_2));
                    break;
                case ftpErrorCustom:
                    AddressLabel.setText(RTApplication.getContext().getString(R.string.error));
                    Address1TextView.setTextColor(RTApplication.getContext().getColor(R.color.red));
                    Address1TextView.setText(ftperrorcustom);
                    break;
            }
        }
        else {
            Address1TextView.setTextColor(RTApplication.getContext().getColor(R.color.FontColor));
            AddressLabel.setText(RTApplication.getContext().getString(R.string.addresses));
            StatusTextView.setText(getString(R.string.ftp_credentials, password));

            if (!localaddresses.isEmpty())
                Address1TextView.setText(localaddresses.get(0));
            if (localaddresses.size() > 1)
                Address2TextView.setText(localaddresses.get(1));
            if (localaddresses.size() > 2)
                Address3TextView.setText(localaddresses.get(2));

            buttonStart.setText(RTApplication.getContext().getString(R.string.stop));
        }
    }

    View.OnClickListener buttonclick = v -> {
        // Закрываем диалоговое окно
        if (v == buttonStart) {
            ftperror = FTPError.ftpNone;
            if (!ftpstarted) {
                localaddresses.clear();
                getLocalIpAddresses(localaddresses);
                if (localaddresses.isEmpty()) {
                    ftperror = FTPError.ftpLocalAddress;
                } else {
                    int port = Utils.parseInt(PortEditTextNumberSigned.getText().toString());
                    if (port < 4000 || port > 65535) {
                        ftperror = FTPError.ftpLocalPort;
                    } else {
                        RTApplication.getPreferencesData().setFTPPort(port);
                        startFTP(port);
                    }

                }
            }
            else {
                ftpstarted = false;
                stopFTP();
            }
            ViewStateTexts();
        }

        if (v == buttonExit) {
            dismiss();
        }
    };

    // onDismiss вызывается при закрытии фрагмента
    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);

        ftpstarted = false;
        stopFTP();
        RTApplication.getPreferencesData().putAllPreferences();
    }

    // onCancel вызывается при нажатии на "назад"
    @Override
    public void onCancel(@NonNull DialogInterface dialog) {
        super.onCancel(dialog);
    }

    FTPServer server;

    private static final class InboxUpload extends FilterOutputStream implements IFileSystem.Upload {
        private final Path staging;
        private final Path destination;
        private boolean published;

        InboxUpload(Path staging, Path destination) throws IOException {
            super(Files.newOutputStream(staging, StandardOpenOption.WRITE));
            this.staging = staging;
            this.destination = destination;
        }

        @Override
        public void write(byte[] data, int offset, int length) throws IOException {
            out.write(data, offset, length);
        }

        @Override
        public void commit() throws IOException {
            out.close();
            synchronized (InboxUpload.class) {
                Files.move(staging, destination);
                published = true;
            }
        }

        @Override
        public void close() throws IOException {
            try {
                out.close();
            } finally {
                if (!published)
                    Files.deleteIfExists(staging);
            }
        }
    }

    public void startFTP(int port) {
        String musicPath = RTApplication.getPreferencesData().getBaseDirectory();
        File musicDir = new File(musicPath);
        File inbox = new File(musicDir, "FTP-Inbox");
        try {
            if (musicPath.isEmpty() || !musicDir.isDirectory()
                    || (!inbox.isDirectory() && !inbox.mkdir())
                    || !inbox.getCanonicalFile().equals(
                            new File(musicDir.getCanonicalFile(), "FTP-Inbox"))
                    || !inbox.canWrite()) {
                throw new IOException(getString(R.string.ftp_folder_error));
            }

            NativeFileSystem fs = new NativeFileSystem(inbox) {
                @Override
                public OutputStream writeFile(File file, long start) throws IOException {
                    if (start != 0 || file.exists())
                        throw new IOException("Upload resume and overwrite are disabled");
                    Path destination = file.toPath();
                    Path staging = Files.createTempFile(destination.getParent(), ".upload-", ".part");
                    try {
                        return new InboxUpload(staging, destination);
                    } catch (IOException error) {
                        Files.deleteIfExists(staging);
                        throw error;
                    }
                }

                @Override
                public void delete(File file) throws IOException {
                    throw new IOException("Deletion is disabled");
                }

                @Override
                public void rename(File from, File to) throws IOException {
                    throw new IOException("Renaming is disabled");
                }

                @Override
                public void chmod(File file, int permissions) throws IOException {
                    throw new IOException("Changing permissions is disabled");
                }

                @Override
                public void touch(File file, long time) throws IOException {
                    throw new IOException("Changing timestamps is disabled");
                }
            };

            String sessionPassword = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            server = new FTPServer(new IUserAuthenticator() {
                @Override
                public boolean needsUsername(FTPConnection connection) {
                    return true;
                }

                @Override
                public boolean needsPassword(FTPConnection connection, String username, InetAddress host) {
                    return true;
                }

                @Override
                public NativeFileSystem authenticate(FTPConnection connection, InetAddress host,
                                                     String username, String suppliedPassword) {
                    if (!"rtplayer".equals(username) || !sessionPassword.equals(suppliedPassword))
                        throw new AuthException();
                    return fs;
                }
            });
            server.listen(port);
            password = sessionPassword;
            ftpstarted = true;
            main.postDelayed(expire, SESSION_TIMEOUT_MS);
            Toast.makeText(requireContext(), inbox.getPath(), Toast.LENGTH_SHORT).show();
        } catch (IOException | SecurityException error) {
            stopFTP();
            ftperror = FTPError.ftpErrorCustom;
            ftperrorcustom = error.getMessage();
            Log.w("RTPlayer", "FTP start failed", error);
        }
    }

    public void stopFTP() {
        main.removeCallbacks(expire);
        ftpstarted = false;
        password = null;
        FTPServer current = server;
        server = null;
        if (current != null) {
            try {
                current.close();
            } catch (IOException error) {
                Log.w("RTPlayer", "FTP stop failed", error);
            }
        }
    }

    @Override
    public void onDestroyView() {
        stopFTP();
        super.onDestroyView();
    }

    public void getLocalIpAddresses(ArrayList<String> adresses) {
        try {
            for (Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces(); en.hasMoreElements();) {
                NetworkInterface intf = en.nextElement();
                for (Enumeration<InetAddress> enumIpAddr = intf.getInetAddresses(); enumIpAddr.hasMoreElements(); ) {
                    InetAddress inetAddress = enumIpAddr.nextElement();
                    if (!inetAddress.isLoopbackAddress() && inetAddress instanceof Inet4Address) {
                        adresses.add(inetAddress.getHostAddress() + " (" + intf.getName() + ")");
                    }
                }
            }
        } catch (SocketException ex) {
            Log.e("rtplayer_tag", ex.toString());
        }
    }

}
