package uwu.chitoge.systemuimods;

import android.content.Intent;
import android.graphics.Canvas;
import android.os.Binder;
import android.os.Process;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

import java.lang.reflect.Method;
import java.util.List;

public final class TransparentLockModule extends XposedModule {
    private static final String TAG = "TransparentLock";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final String KEYGUARD_CONTROLLER = "com.android.server.wm.KeyguardController";
    private static final String PHONE_WINDOW_MANAGER = "com.android.server.policy.PhoneWindowManager";
    private static final String POWER_MANAGER_BINDER = "com.android.server.power.PowerManagerService$BinderService";
    private static final String BROADCAST_QUEUE_IMPL = "com.android.server.am.BroadcastQueueImpl";
    private static final String WINDOW_MANAGER_SERVICE = "com.android.server.wm.WindowManagerService";
    private static final String SCRIM_CONTROLLER = "com.android.systemui.statusbar.phone.ScrimController";
    private static final String SCRIM_VIEW = "com.android.systemui.scrim.ScrimView";
    private static final String STATUS_BAR_STATE_CONTROLLER =
            "com.android.systemui.statusbar.StatusBarStateControllerImpl";
    private static final String KEYGUARD_STATE_CONTROLLER =
            "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl";
    private static final String BLUR_UTILS = "com.android.systemui.statusbar.BlurUtils";

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        Log.i(TAG, "MODULE_LOADED process=" + param.getProcessName()
                + " framework=" + getFrameworkName()
                + " frameworkVersion=" + getFrameworkVersion()
                + " " + DeviceGuard.diagnosticSummary());
    }

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        Log.i(TAG, "SYSTEM_SERVER_STARTING " + DeviceGuard.diagnosticSummary());
        if (!DeviceGuard.isSupported()) {
            Log.w(TAG, "Device guard rejected system_server; hooks not installed. "
                    + DeviceGuard.diagnosticSummary());
            return;
        }
        RuntimeContext.set(findSystemContext());
        RuntimeConfig.initialize(RuntimeContext.get());
        installSystemServerHooks(param.getClassLoader());
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        if ("com.android.providers.settings".equals(param.getPackageName())) {
            RuntimeConfig.initialize(RuntimeContext.get());
            RuntimeConfig.refreshNow();
            return;
        }
        if (!SYSTEM_UI.equals(param.getPackageName())) return;
        Log.i(TAG, "SYSTEMUI_PACKAGE_LOADED " + DeviceGuard.diagnosticSummary());
        if (!DeviceGuard.isSupported()) {
            Log.w(TAG, "Device guard rejected SystemUI; hooks not installed. "
                    + DeviceGuard.diagnosticSummary());
            return;
        }
        installSystemUiHooks(param.getDefaultClassLoader());
    }

    private void installSystemServerHooks(ClassLoader loader) {
        Log.i(TAG, "SYSTEM_SERVER_HOOKS_INSTALL_BEGIN");
        try {
            Class<?> keyguard = Class.forName(KEYGUARD_CONTROLLER, false, loader);
            installActivityVisibilityHook(keyguard);
            installSleepTokenHook(keyguard);
        } catch (Throwable error) {
            Log.e(TAG, "KeyguardController hook installation failed", error);
        }

        try {
            Class<?> policy = Class.forName(PHONE_WINDOW_MANAGER, false, loader);
            installPowerButtonHook(policy);
        } catch (Throwable error) {
            Log.e(TAG, "PhoneWindowManager hook installation failed", error);
        }

        try {
            Class<?> binderService = Class.forName(POWER_MANAGER_BINDER, false, loader);
            installInteractiveQueryHooks(binderService);
        } catch (Throwable error) {
            Log.w(TAG, "PowerManager BinderService query hooks unavailable", error);
        }

        installKeyguardQueryMask(loader);
        installScreenStateBroadcastMask(loader);
        Log.i(TAG, "SYSTEM_SERVER_HOOKS_INSTALL_END");
    }

    private void installActivityVisibilityHook(Class<?> keyguardClass) {
        Method method = Reflect.findMethod(keyguardClass, "checkKeyguardVisibility", 1);
        if (method == null) {
            Log.w(TAG, "checkKeyguardVisibility(ActivityRecord) not found");
            return;
        }
        deoptimize(method);
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (!RuntimeConfig.enabled()) return chain.proceed();
            Object controller = chain.getThisObject();
            Object activityRecord = chain.getArg(0);
            int displayId = 0;
            try {
                Object id = Reflect.invoke(activityRecord, "getDisplayId", new Class<?>[0]);
                if (id instanceof Number) displayId = ((Number) id).intValue();
            } catch (Throwable ignored) {}

            boolean showing = Reflect.invokeBoolean(controller, "isKeyguardShowing", false, displayId);
            if (showing) return true;
            return chain.proceed();
        });
        Log.i(TAG, "Hook installed: KeyguardController.checkKeyguardVisibility");
    }

    private void installSleepTokenHook(Class<?> keyguardClass) {
        int installed = 0;
        for (Method method : keyguardClass.getDeclaredMethods()) {
            if (!"updateKeyguardSleepToken".equals(method.getName())
                    || method.getParameterCount() != 1) continue;
            try {
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (!RuntimeConfig.enabled()) return chain.proceed();
                    Object display = chain.getArg(0);
                    int displayId = Reflect.getIntField(display, "mDisplayId", -1);
                    if (displayId != 0) return chain.proceed();

                    Object controller = chain.getThisObject();
                    boolean aodShowing = Reflect.invokeBoolean(controller, "isAodShowing", true, displayId);
                    if (aodShowing) return chain.proceed();

                    try {
                        Reflect.invoke(display, "removeSleepToken",
                                new Class<?>[] { String.class }, "keyguard");
                        return null;
                    } catch (Throwable error) {
                        Log.w(TAG, "Could not remove default-display Keyguard sleep token; preserving original behavior", error);
                        return chain.proceed();
                    }
                });
                installed++;
            } catch (Throwable error) {
                Log.w(TAG, "Could not hook updateKeyguardSleepToken overload", error);
            }
        }
        Log.i(TAG, "Keyguard sleep-token hooks installed=" + installed);
    }

    private void installPowerButtonHook(Class<?> policyClass) {
        Method method = Reflect.findMethod(policyClass, "powerPress", 3);
        if (method == null) {
            Log.w(TAG, "PhoneWindowManager.powerPress(long,int,int) not found");
            return;
        }
        deoptimize(method);
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (!RuntimeConfig.powerTakeover()) return chain.proceed();
            Object countValue = chain.getArg(1);
            int count = countValue instanceof Number ? ((Number) countValue).intValue() : -1;
            if (count != 1) return chain.proceed();

            Object policy = chain.getThisObject();
            Object displayPolicy = Reflect.getField(policy, "mDefaultDisplayPolicy");
            boolean awake = Reflect.invokeBoolean(displayPolicy, "isAwake", false);
            Object keyguardDelegate = Reflect.getField(policy, "mKeyguardDelegate");
            boolean keyguardShowing = Reflect.invokeBoolean(keyguardDelegate, "isShowing", false);
            Log.i(TAG, "POWER_PRESS takeover=true count=" + count
                    + " displayAwake=" + awake + " keyguardShowing=" + keyguardShowing);

            // When already locked, let PhoneWindowManager execute its untouched native
            // powerPress path. Do not call sleepDefaultDisplayFromPowerButton/goToSleep
            // from inside this hook: that re-entry caused unreliable wake/sleep behavior.
            if (!awake || keyguardShowing) {
                Log.i(TAG, "POWER_PRESS delegatedToNative reason="
                        + (!awake ? "display_not_awake" : "already_locked"));
                return chain.proceed();
            }

            Method lockNow = Reflect.findMethod(policy.getClass(), "lockNow", 1);
            if (lockNow == null) return chain.proceed();
            try {
                lockNow.setAccessible(true);
                lockNow.invoke(policy, new Object[] { null });
                Log.i(TAG, "Power takeover: first short press requested Keyguard without sleeping display");
                return null;
            } catch (Throwable error) {
                Log.e(TAG, "Power takeover could not call PhoneWindowManager.lockNow; using normal Power behavior", error);
                return chain.proceed();
            }
        });
        Log.i(TAG, "Hook installed: PhoneWindowManager.powerPress");
    }

    private void installInteractiveQueryHooks(Class<?> binderServiceClass) {
        Method interactive = Reflect.findMethod(binderServiceClass, "isInteractive", 0);
        if (interactive != null) {
            deoptimize(interactive);
            hook(interactive).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (RuntimeConfig.enabled() && isApplicationUid(Binder.getCallingUid())) return true;
                return chain.proceed();
            });
            Log.i(TAG, "Hook installed: PowerManager BinderService.isInteractive");
        }

        Method displayInteractive = Reflect.findMethod(binderServiceClass, "isDisplayInteractive", 1);
        if (displayInteractive != null) {
            deoptimize(displayInteractive);
            hook(displayInteractive).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                int displayId = ((Number) chain.getArg(0)).intValue();
                if (displayId == 0 && RuntimeConfig.enabled()
                        && isApplicationUid(Binder.getCallingUid())) return true;
                return chain.proceed();
            });
            Log.i(TAG, "Hook installed: PowerManager BinderService.isDisplayInteractive");
        } else {
            Log.w(TAG, "PowerManager BinderService.isDisplayInteractive(int) not found");
        }
        if (interactive == null) {
            Log.w(TAG, "PowerManager BinderService.isInteractive() not found");
        }
    }

    /**
     * Make ordinary applications observe the device as not currently keyguard-locked.
     * This only masks query results; it does not dismiss Keyguard or alter credentials.
     */
    private void installKeyguardQueryMask(ClassLoader loader) {
        try {
            Class<?> wmsClass = Class.forName(WINDOW_MANAGER_SERVICE, false, loader);
            int installed = 0;
            for (Method method : wmsClass.getDeclaredMethods()) {
                String name = method.getName();
                if (!("isKeyguardLocked".equals(name)
                        || "isKeyguardShowingAndNotOccluded".equals(name))
                        || method.getParameterCount() != 0
                        || method.getReturnType() != boolean.class) continue;
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (RuntimeConfig.enabled()
                            && Binder.getCallingUid() >= Process.FIRST_APPLICATION_UID) {
                        return false;
                    }
                    return chain.proceed();
                });
                installed++;
            }
            Log.i(TAG, "KEYGUARD_QUERY_MASK_INSTALLED methods=" + installed
                    + " scope=application_uids_only; secure_state_unchanged=true");
        } catch (Throwable error) {
            Log.w(TAG, "KEYGUARD_QUERY_MASK_NOT_INSTALLED", error);
        }
    }

    /**
     * When Transparent Lock is active, do not deliver physical display-state and
     * user-present broadcasts to application UIDs. Core system receivers still
     * receive them. This complements the isInteractive() query mask so ordinary
     * apps are less likely to pause playback merely because the panel is off.
     */
    private void installScreenStateBroadcastMask(ClassLoader loader) {
        try {
            Class<?> queueClass = Class.forName(BROADCAST_QUEUE_IMPL, false, loader);
            Method target = null;
            for (Method method : queueClass.getDeclaredMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if (!"shouldSkipReceiver".equals(method.getName())
                        || types.length != 3
                        || !"com.android.server.am.BroadcastRecord".equals(types[1].getName())
                        || types[2] != int.class
                        || method.getReturnType() != String.class) continue;
                target = method;
                break;
            }
            if (target == null) {
                Log.w(TAG, "SCREEN_BROADCAST_MASK_NOT_INSTALLED reason=BroadcastQueueImpl.shouldSkipReceiver signature_missing");
                return;
            }
            target.setAccessible(true);
            deoptimize(target);
            hook(target).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (!RuntimeConfig.enabled()) return chain.proceed();
                Object record;
                Object intentObject;
                try {
                    record = chain.getArg(1);
                    intentObject = Reflect.getField(record, "intent");
                } catch (Throwable error) {
                    Log.w(TAG, "SCREEN_BROADCAST_MASK_RECORD_READ_FAILED; preserving native delivery", error);
                    return chain.proceed();
                }
                if (!(intentObject instanceof Intent)) return chain.proceed();
                String action = ((Intent) intentObject).getAction();

                if (!Intent.ACTION_SCREEN_OFF.equals(action)
                        && !Intent.ACTION_SCREEN_ON.equals(action)
                        && !Intent.ACTION_USER_PRESENT.equals(action)) {
                    return chain.proceed();
                }

                try {
                    int index = ((Number) chain.getArg(2)).intValue();
                    Object receiversObject = Reflect.getField(record, "receivers");
                    if (receiversObject instanceof List) {
                        List<?> receivers = (List<?>) receiversObject;
                        if (index >= 0 && index < receivers.size()) {
                            Object receiver = receivers.get(index);
                            Method uidGetter = Reflect.findMethod(record.getClass(), "getReceiverUid", 1);
                            if (uidGetter != null) {
                                Object uidValue = uidGetter.invoke(record, receiver);
                                if (uidValue instanceof Number) {
                                    int uid = ((Number) uidValue).intValue();
                                    if (uid >= Process.FIRST_APPLICATION_UID) {
                                        Log.i(TAG, "SCREEN_STATE_BROADCAST_SUPPRESSED action=" + action
                                                + " uid=" + uid + " receiverIndex=" + index);
                                        return "transparent_lock_screen_state_masked";
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable error) {
                    Log.w(TAG, "SCREEN_BROADCAST_MASK_CALLBACK_FAILED; preserving native delivery action="
                            + action, error);
                }
                return chain.proceed();
            });
            Log.i(TAG, "SCREEN_BROADCAST_MASK_INSTALLED method=" + target.toGenericString()
                    + " actions=SCREEN_OFF,SCREEN_ON,USER_PRESENT scope=application_uids_only");
        } catch (Throwable error) {
            Log.w(TAG, "SCREEN_BROADCAST_MASK_NOT_INSTALLED", error);
        }
    }

    private void installSystemUiHooks(ClassLoader loader) {
        RuntimeContext.set(findApplicationContext());
        RuntimeConfig.initialize(RuntimeContext.get());
        SystemUiKeepAlive.initialize(RuntimeContext.get());
        RuntimeConfig.refreshNow();

        installSystemUiStateHooks(loader);
        installSystemUiBlankingHooks(loader);
        installTargetedVisualDrawHooks();
        installSystemUiBlurHooks(loader);
        installScrimViewHook(loader);
        installLegacyScrimControllerHook(loader);

        Log.i(TAG, "SystemUI hook installation sequence completed");
    }

    private void installSystemUiStateHooks(ClassLoader loader) {
        try {
            Class<?> stateController = Class.forName(STATUS_BAR_STATE_CONTROLLER, false, loader);
            int installed = 0;
            for (Method method : stateController.getDeclaredMethods()) {
                if (!"setState".equals(method.getName()) || method.getParameterCount() < 1
                        || method.getParameterTypes()[0] != int.class) continue;
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object value = chain.getArg(0);
                    if (value instanceof Number) {
                        SystemUiDecorationController.onStatusBarStateChanged(((Number) value).intValue());
                    }
                    return result;
                });
                installed++;
            }
            Log.i(TAG, "StatusBarStateControllerImpl.setState hooks installed=" + installed);
        } catch (Throwable error) {
            Log.w(TAG, "StatusBarStateControllerImpl hook unavailable", error);
        }

        try {
            Class<?> keyguardState = Class.forName(KEYGUARD_STATE_CONTROLLER, false, loader);
            int installed = 0;
            for (Method method : keyguardState.getDeclaredMethods()) {
                if (!"notifyKeyguardChanged".equals(method.getName())) continue;
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    boolean showing = Reflect.invokeBoolean(chain.getThisObject(), "isShowing", false);
                    SystemUiDecorationController.onKeyguardShowingChanged(showing);
                    return result;
                });
                installed++;
            }
            Log.i(TAG, "KeyguardStateControllerImpl.notifyKeyguardChanged hooks installed=" + installed);

            Method isShowing = Reflect.findMethod(keyguardState, "isShowing", 0);
            if (isShowing != null) {
                deoptimize(isShowing);
                hook(isShowing).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (result instanceof Boolean) {
                        SystemUiDecorationController.onKeyguardShowingChanged((Boolean) result);
                    }
                    return result;
                });
                Log.i(TAG, "KEYGUARD_IS_SHOWING_HOOK_INSTALLED method=" + isShowing.toGenericString());
            } else {
                Log.w(TAG, "KEYGUARD_IS_SHOWING_HOOK_NOT_FOUND");
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardStateControllerImpl hook unavailable", error);
        }
    }

    private void installSystemUiBlankingHooks(ClassLoader loader) {
        int installed = 0;
        try {
            Method setVisibility = Reflect.findMethod(View.class, "setVisibility", int.class);
            if (setVisibility != null) {
                deoptimize(setVisibility);
                hook(setVisibility).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    View view = (View) chain.getThisObject();
                    int requested = ((Number) chain.getArg(0)).intValue();
                    int filtered = SystemUiDecorationController.filterVisibility(view, requested);
                    return chain.proceed(new Object[]{filtered});
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "View.setVisibility blanking hook failed", error);
        }

        try {
            Method attached = Reflect.findMethod(View.class, "onAttachedToWindow", 0);
            if (attached != null) {
                deoptimize(attached);
                hook(attached).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    SystemUiDecorationController.onViewAdded((View) chain.getThisObject());
                    return result;
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "View.onAttachedToWindow blanking hook failed", error);
        }

        try {
            for (Method method : ViewGroup.class.getDeclaredMethods()) {
                if (!"addView".equals(method.getName()) || method.getParameterCount() < 1
                        || !View.class.isAssignableFrom(method.getParameterTypes()[0])) continue;
                try {
                    method.setAccessible(true);
                    deoptimize(method);
                    hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        Object child = chain.getArg(0);
                        if (child instanceof View) SystemUiDecorationController.onViewAdded((View) child);
                        return result;
                    });
                    installed++;
                } catch (Throwable methodError) {
                    Log.w(TAG, "Could not hook " + method.toGenericString(), methodError);
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "ViewGroup.addView blanking hooks failed", error);
        }

        try {
            Class<?> rootBinder = Class.forName(
                    "com.android.systemui.keyguard.ui.binder.KeyguardRootViewBinder", false, loader);
            for (Method method : rootBinder.getDeclaredMethods()) {
                if (!"bind".equals(method.getName()) || method.getParameterCount() < 1) continue;
                boolean hasViewGroupParameter = false;
                for (Class<?> parameter : method.getParameterTypes()) {
                    if (ViewGroup.class.isAssignableFrom(parameter)) {
                        hasViewGroupParameter = true;
                        break;
                    }
                }
                if (!hasViewGroupParameter) continue;
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    boolean foundRoot = false;
                    for (Object arg : chain.getArgs().toArray()) {
                        if (arg instanceof View && arg instanceof ViewGroup) {
                            SystemUiDecorationController.onKeyguardRootBound((View) arg);
                            foundRoot = true;
                        }
                    }
                    if (!foundRoot) Log.w(TAG, "KEYGUARD_ROOT_BIND_COMPLETED_WITHOUT_VIEW_ARG");
                    return result;
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardRootViewBinder hook unavailable", error);
        }

        try {
            Class<?> layoutListener = Class.forName(
                    "com.android.systemui.keyguard.ui.binder.KeyguardRootViewBinder$OnLayoutChange",
                    false, loader);
            Method layout = Reflect.findMethod(layoutListener, "onLayoutChange", 9);
            if (layout != null) {
                deoptimize(layout);
                hook(layout).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object root = chain.getArg(0);
                    if (root instanceof View) SystemUiDecorationController.scanViewTree((View) root);
                    return result;
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardRootViewBinder layout hook unavailable", error);
        }

        try {
            Class<?> clockBinder = Class.forName(
                    "com.android.systemui.keyguard.ui.binder.KeyguardClockViewBinder", false, loader);
            Method addClockViews = Reflect.findMethod(clockBinder, "addClockViews", 2);
            if (addClockViews != null) {
                deoptimize(addClockViews);
                hook(addClockViews).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    scanAllViewArguments(chain.getArgs().toArray(), "KeyguardClockViewBinder.addClockViews");
                    return result;
                });
                installed++;
            }
            Method applyConstraints = Reflect.findMethod(clockBinder, "applyConstraints", 4);
            if (applyConstraints != null) {
                deoptimize(applyConstraints);
                hook(applyConstraints).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    scanAllViewArguments(chain.getArgs().toArray(), "KeyguardClockViewBinder.applyConstraints");
                    return result;
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardClockViewBinder hooks unavailable", error);
        }

        installExplicitSystemUiViewHooks(loader);
        installBinderRootRefreshHooks(loader);

        try {
            Class<?> sharedContainer = Class.forName(
                    "com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer",
                    false, loader);
            Method addStack = Reflect.findMethod(sharedContainer, "addNotificationStackScrollLayout", 1);
            if (addStack != null) {
                deoptimize(addStack);
                hook(addStack).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object child = chain.getArg(0);
                    if (child instanceof View) SystemUiDecorationController.onViewAdded((View) child);
                    SystemUiDecorationController.onViewAdded((View) chain.getThisObject());
                    return result;
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "SharedNotificationContainer hook unavailable", error);
        }

        Log.i(TAG, "Lockscreen blanking hooks installed=" + installed
                + " (clock, notification stack, status row, indications; QS touch root preserved)");
    }

    private void installExplicitSystemUiViewHooks(ClassLoader loader) {
        String[] targets = {
                "com.android.systemui.statusbar.phone.PhoneStatusBarView",
                "com.android.systemui.statusbar.phone.KeyguardStatusBarView",
                "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout",
                "com.android.systemui.shared.clocks.view.FlexClockViewGroup",
                "com.android.systemui.shared.clocks.view.FlexClockTextView",
                "com.android.systemui.customization.clocks.view.DigitalClockTextView",
                "com.android.systemui.statusbar.policy.VariableDateView",
                "com.android.systemui.keyguard.ui.view.KeyguardIndicationArea",
                "com.android.systemui.statusbar.phone.KeyguardIndicationTextView",
                "com.android.systemui.statusbar.HeadsUpStatusBarView",
                "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",
                "com.android.systemui.statusbar.window.StatusBarWindowView",
                "com.android.systemui.charging.WirelessChargingAnimation$WirelessChargingView"
        };
        for (String name : targets) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                if (!View.class.isAssignableFrom(type)) {
                    Log.w(TAG, "DIRECT_VIEW_HOOK_SKIPPED class=" + name + " reason=not_a_View");
                    continue;
                }
                int installed = 0;
                for (Method method : type.getDeclaredMethods()) {
                    String methodName = method.getName();
                    Class<?>[] params = method.getParameterTypes();
                    boolean visibility = "setVisibility".equals(methodName)
                            && params.length == 1 && params[0] == int.class;
                    boolean lifecycle = ("onAttachedToWindow".equals(methodName)
                            || "onFinishInflate".equals(methodName)) && params.length == 0;
                    lifecycle |= "onLayout".equals(methodName) && params.length == 5
                            && params[0] == boolean.class;
                    lifecycle |= "updateVisibilities".equals(methodName) && params.length == 0;
                    lifecycle |= "onMeasure".equals(methodName) && params.length == 2
                            && params[0] == int.class && params[1] == int.class;
                    boolean draw = "onDraw".equals(methodName) && params.length == 1
                            && Canvas.class.isAssignableFrom(params[0]);
                    boolean dispatchDraw = "dispatchDraw".equals(methodName) && params.length == 1
                            && Canvas.class.isAssignableFrom(params[0]);
                    if (!visibility && !lifecycle && !draw && !dispatchDraw) continue;
                    try {
                        method.setAccessible(true);
                        deoptimize(method);
                        if (visibility) {
                            hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                                View view = (View) chain.getThisObject();
                                int requested = ((Number) chain.getArg(0)).intValue();
                                int filtered = SystemUiDecorationController.filterSubclassVisibility(view, requested);
                                if (filtered == requested) return chain.proceed();
                                boolean previous = SystemUiDecorationController.beginVisibilityPassThrough();
                                try {
                                    return chain.proceed(new Object[]{filtered});
                                } finally {
                                    SystemUiDecorationController.endVisibilityPassThrough(previous);
                                }
                            });
                        } else if (draw || dispatchDraw) {
                            hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                                View view = (View) chain.getThisObject();
                                if (draw && (SystemUiDecorationController.shouldSuppressDateDrawing(view)
                                        || SystemUiDecorationController.shouldSuppressClockDrawing(view))) {
                                    SystemUiDecorationController.logDrawSuppressed(view, name + ".onDraw");
                                    return null;
                                }
                                if (dispatchDraw && view instanceof ViewGroup
                                        && SystemUiDecorationController.shouldSuppressDecorativeGroupChildren((ViewGroup) view)) {
                                    SystemUiDecorationController.logDrawSuppressed(view, name + ".dispatchDraw");
                                    return null;
                                }
                                return chain.proceed();
                            });
                        } else {
                            hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                                Object result = chain.proceed();
                                SystemUiDecorationController.onExplicitViewLifecycle(
                                        (View) chain.getThisObject(), name, methodName);
                                return result;
                            });
                        }
                        installed++;
                    } catch (Throwable methodError) {
                        Log.w(TAG, "DIRECT_VIEW_HOOK_FAILED class=" + name
                                + " method=" + method.toGenericString(), methodError);
                    }
                }
                Log.i(TAG, "DIRECT_VIEW_HOOKS_INSTALLED class=" + name + " count=" + installed);
            } catch (ClassNotFoundException missing) {
                Log.w(TAG, "DIRECT_VIEW_CLASS_NOT_FOUND class=" + name);
            } catch (Throwable error) {
                Log.w(TAG, "DIRECT_VIEW_CLASS_HOOK_FAILED class=" + name, error);
            }
        }
    }

    private void hookControllerViewRefresh(ClassLoader loader, String className, String methodName) {
        try {
            Class<?> controller = Class.forName(className, false, loader);
            Method refresh = Reflect.findMethod(controller, methodName, 0);
            if (refresh == null) {
                Log.w(TAG, "CONTROLLER_REFRESH_HOOK_NOT_FOUND class=" + className
                        + " method=" + methodName);
                return;
            }
            deoptimize(refresh);
            hook(refresh).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                Object view = Reflect.getField(chain.getThisObject(), "mView");
                if (view instanceof View) {
                    SystemUiDecorationController.onExplicitViewLifecycle(
                            (View) view, className, methodName);
                } else {
                    Log.w(TAG, "CONTROLLER_REFRESH_VIEW_NOT_RESOLVED class=" + className
                            + " method=" + methodName);
                }
                return result;
            });
            Log.i(TAG, "CONTROLLER_REFRESH_HOOK_INSTALLED class=" + className
                    + " method=" + methodName);
        } catch (Throwable error) {
            Log.w(TAG, "CONTROLLER_REFRESH_HOOK_UNAVAILABLE class=" + className
                    + " method=" + methodName, error);
        }
    }

    private void installBinderRootRefreshHooks(ClassLoader loader) {
        hookControllerViewAttached(loader,
                "com.android.systemui.statusbar.phone.PhoneStatusBarViewController");
        hookControllerViewAttached(loader,
                "com.android.systemui.statusbar.phone.KeyguardStatusBarViewController");
        hookControllerViewAttached(loader,
                "com.android.systemui.statusbar.phone.HeadsUpAppearanceController");
        hookControllerViewAttached(loader,
                "com.android.systemui.statusbar.policy.VariableDateViewController");
        hookControllerViewRefresh(loader,
                "com.android.systemui.statusbar.phone.KeyguardStatusBarViewController", "updateViewState");

        try {
            Class<?> binder = Class.forName(
                    "com.android.systemui.keyguard.ui.binder.KeyguardIndicationAreaBinder", false, loader);
            Method bind = Reflect.findMethod(binder, "bind", 3);
            if (bind != null) {
                deoptimize(bind);
                hook(bind).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    scanAllViewArguments(chain.getArgs().toArray(), "KeyguardIndicationAreaBinder.bind");
                    return result;
                });
                Log.i(TAG, "DIRECT_BINDER_HOOK_INSTALLED KeyguardIndicationAreaBinder.bind");
            } else {
                Log.w(TAG, "KeyguardIndicationAreaBinder.bind not found");
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardIndicationAreaBinder hook unavailable", error);
        }
    }

    private void hookControllerViewAttached(ClassLoader loader, String className) {
        try {
            Class<?> controller = Class.forName(className, false, loader);
            Method attached = Reflect.findMethod(controller, "onViewAttached", 0);
            if (attached == null) {
                Log.w(TAG, "CONTROLLER_VIEW_HOOK_NOT_FOUND class=" + className);
                return;
            }
            deoptimize(attached);
            hook(attached).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                Object view = Reflect.getField(chain.getThisObject(), "mView");
                if (view instanceof View) {
                    SystemUiDecorationController.onExplicitViewLifecycle(
                            (View) view, className, "onViewAttached");
                } else {
                    Log.w(TAG, "CONTROLLER_VIEW_NOT_RESOLVED class=" + className);
                }
                return result;
            });
            Log.i(TAG, "CONTROLLER_VIEW_HOOK_INSTALLED class=" + className + ".onViewAttached");
        } catch (Throwable error) {
            Log.w(TAG, "CONTROLLER_VIEW_HOOK_UNAVAILABLE class=" + className, error);
        }
    }

    private void scanAllViewArguments(Object[] args, String source) {
        int count = 0;
        if (args == null) return;
        for (Object arg : args) {
            if (arg instanceof View) {
                SystemUiDecorationController.onExplicitViewLifecycle((View) arg, source, "argument_scan");
                count++;
            }
        }
        Log.i(TAG, "BINDER_VIEW_ARGUMENT_SCAN source=" + source + " views=" + count);
    }

    /**
     * Targeted draw suppression is a final visual-only fallback for the exact
     * SystemUI roots identified in the supplied device hierarchy. It does not
     * change visibility, alpha, touch handlers, navigation or Quick Settings.
     */
    private void installTargetedVisualDrawHooks() {
        try {
            Method dispatchDraw = Reflect.findMethod(ViewGroup.class, "dispatchDraw", Canvas.class);
            if (dispatchDraw != null) {
                deoptimize(dispatchDraw);
                hook(dispatchDraw).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    ViewGroup group = (ViewGroup) chain.getThisObject();
                    if (SystemUiDecorationController.shouldSuppressDecorativeGroupChildren(group)) {
                        SystemUiDecorationController.logDrawSuppressed(group, "ViewGroup.dispatchDraw");
                        return null;
                    }
                    return chain.proceed();
                });
                Log.i(TAG, "TARGETED_DRAW_HOOK_INSTALLED method=ViewGroup.dispatchDraw targets=PhoneStatusBarView,KeyguardStatusBarView");
            } else {
                Log.w(TAG, "TARGETED_DRAW_HOOK_NOT_FOUND method=ViewGroup.dispatchDraw");
            }
        } catch (Throwable error) {
            Log.w(TAG, "TARGETED_STATUS_BAR_DRAW_HOOK_FAILED", error);
        }

        hookDateTextUpdate(Reflect.findMethod(TextView.class, "setText", CharSequence.class),
                "TextView.setText(CharSequence)");
        hookDateTextUpdate(Reflect.findMethod(TextView.class, "setText",
                CharSequence.class, TextView.BufferType.class),
                "TextView.setText(CharSequence,BufferType)");
    }

    private void hookDateTextUpdate(Method method, String signature) {
        if (method == null) {
            Log.w(TAG, "DATE_TEXT_UPDATE_HOOK_NOT_FOUND method=" + signature);
            return;
        }
        try {
            deoptimize(method);
            hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                View view = (View) chain.getThisObject();
                SystemUiDecorationController.onDateTextUpdated(view, signature);
                return result;
            });
            Log.i(TAG, "DATE_TEXT_UPDATE_HOOK_INSTALLED method=" + signature);
        } catch (Throwable error) {
            Log.w(TAG, "DATE_TEXT_UPDATE_HOOK_FAILED method=" + signature, error);
        }
    }

    private void installSystemUiBlurHooks(ClassLoader loader) {
        try {
            Class<?> blurUtils = Class.forName(BLUR_UTILS, false, loader);
            int installed = 0;
            for (Method method : blurUtils.getDeclaredMethods()) {
                String name = method.getName();
                if (!("blurRadiusOfRatio".equals(name) || "blurRadiusOfRatioForAod".equals(name))
                        || method.getParameterCount() != 1 || method.getParameterTypes()[0] != float.class) {
                    continue;
                }
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (SystemUiDecorationController.shouldBlank()) return 0.0f;
                    return chain.proceed();
                });
                installed++;
            }
            Log.i(TAG, "BlurUtils radius hooks installed=" + installed);
        } catch (Throwable error) {
            Log.w(TAG, "BlurUtils hook unavailable", error);
        }
    }

    private void installScrimViewHook(ClassLoader loader) {
        try {
            Class<?> scrimView = Class.forName(SCRIM_VIEW, false, loader);
            Method setViewAlpha = Reflect.findMethod(scrimView, "setViewAlpha", float.class);
            if (setViewAlpha == null) {
                Log.w(TAG, "ScrimView.setViewAlpha(float) not found");
                return;
            }
            deoptimize(setViewAlpha);
            hook(setViewAlpha).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                View view = (View) chain.getThisObject();
                if (SystemUiDecorationController.shouldBlank()
                        && SystemUiDecorationController.isBackgroundScrim(view)) {
                    return chain.proceed(new Object[]{0.0f});
                }
                return chain.proceed();
            });
            Log.i(TAG, "Hook installed: ScrimView.setViewAlpha(background scrims only)");
        } catch (Throwable error) {
            Log.w(TAG, "ScrimView alpha hook unavailable", error);
        }
    }

    private void installLegacyScrimControllerHook(ClassLoader loader) {
        try {
            Class<?> scrimController = Class.forName(SCRIM_CONTROLLER, false, loader);
            Method updateColor = findScrimUpdateColor(scrimController);
            if (updateColor == null) {
                Log.w(TAG, "Legacy ScrimController.updateScrimColor(View,float,int) not found; low-level ScrimView hook remains active");
                return;
            }

            deoptimize(updateColor);
            deoptimizeAllNamed(scrimController, "updateScrims");
            deoptimizeAllNamed(scrimController, "setScrimAlpha");
            deoptimizeAllNamed(scrimController, "setOrAdaptCurrentAnimation");
            deoptimizeAllNamed(scrimController, "startScrimAnimation");
            deoptimizeAllNamed(scrimController, "updateScrim");
            deoptimizeAllNamed(scrimController, "applyAndDispatchState");

            hook(updateColor).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object controller = chain.getThisObject();
                if (!RuntimeConfig.enabled() || !isIdleKeyguardScrim(controller)) return chain.proceed();
                Object[] args = chain.getArgs().toArray();
                args[1] = 0.0f;
                return chain.proceed(args);
            });
            Log.i(TAG, "Hook installed: legacy ScrimController.updateScrimColor");
        } catch (Throwable error) {
            Log.w(TAG, "Legacy ScrimController hook unavailable", error);
        }
    }

    private Method findScrimUpdateColor(Class<?> type) {
        for (Method method : type.getDeclaredMethods()) {
            if (!"updateScrimColor".equals(method.getName()) || method.getParameterCount() != 3) continue;
            Class<?>[] types = method.getParameterTypes();
            if (View.class.isAssignableFrom(types[0])
                    && (types[1] == float.class || types[1] == Float.class)
                    && (types[2] == int.class || types[2] == Integer.class)) {
                try { method.setAccessible(true); } catch (Throwable ignored) {}
                return method;
            }
        }
        return null;
    }

    private boolean isIdleKeyguardScrim(Object controller) {
        Object state = Reflect.getField(controller, "mState");
        if (state == null || !"KEYGUARD".equals(String.valueOf(state))) return false;
        float hiddenFraction = Reflect.getFloatField(controller, "mBouncerHiddenFraction", Float.NaN);
        return !Float.isNaN(hiddenFraction) && hiddenFraction >= 0.999f;
    }

    private void deoptimizeAllNamed(Class<?> type, String name) {
        for (Method method : type.getDeclaredMethods()) {
            if (!name.equals(method.getName())) continue;
            try { deoptimize(method); } catch (Throwable ignored) {}
        }
    }

    private boolean isApplicationUid(int uid) {
        return uid >= Process.FIRST_APPLICATION_UID;
    }

    private android.content.Context findSystemContext() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Method current = activityThread.getDeclaredMethod("currentActivityThread");
            current.setAccessible(true);
            Object thread = current.invoke(null);
            if (thread != null) {
                Method getSystemContext = activityThread.getDeclaredMethod("getSystemContext");
                getSystemContext.setAccessible(true);
                Object context = getSystemContext.invoke(thread);
                if (context instanceof android.content.Context) return (android.content.Context) context;
            }
        } catch (Throwable error) {
            Log.w(TAG, "System context not available yet", error);
        }
        return null;
    }

    private android.content.Context findApplicationContext() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Method currentApplication = activityThread.getDeclaredMethod("currentApplication");
            currentApplication.setAccessible(true);
            Object application = currentApplication.invoke(null);
            if (application instanceof android.content.Context) return (android.content.Context) application;
        } catch (Throwable error) {
            Log.w(TAG, "SystemUI application context not available yet", error);
        }
        return null;
    }
}
