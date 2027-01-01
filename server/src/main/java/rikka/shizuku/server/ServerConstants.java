package rikka.shizuku.server;

public class ServerConstants {

    public static final int MANAGER_APP_NOT_FOUND = 50;

    public static final String PERMISSION = "io.github.qfynawn.shizukuextra.permission.API_V23";
    public static final String COMPAT_PERMISSION = "moe.shizuku.manager.permission.API_V23";
    public static final String MANAGER_APPLICATION_ID = "io.github.qfynawn.shizukuextra";
    public static final String REQUEST_PERMISSION_ACTION = MANAGER_APPLICATION_ID + ".intent.action.REQUEST_PERMISSION";

    public static final int BINDER_TRANSACTION_getApplications = 10001;
    public static final int BINDER_TRANSACTION_isAutoAdbShell = 10002;

    public static String getRequestedApiPermission(String[] requestedPermissions) {
        if (requestedPermissions == null) {
            return null;
        }
        for (String permission : requestedPermissions) {
            if (PERMISSION.equals(permission)) {
                return PERMISSION;
            }
        }
        for (String permission : requestedPermissions) {
            if (COMPAT_PERMISSION.equals(permission)) {
                return COMPAT_PERMISSION;
            }
        }
        return null;
    }

    public static boolean requestsApiPermission(String[] requestedPermissions) {
        return getRequestedApiPermission(requestedPermissions) != null;
    }
}
