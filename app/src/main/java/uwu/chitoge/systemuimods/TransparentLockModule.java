package uwu.chitoge.systemuimods;

import android.os.Binder;
import android.os.Process;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

import java.lang.reflect.Method;

public final class TransparentLockModule extends XposedModule {
    private static final String TAG = "TransparentLock";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final String KEYGUARD_CONTROLLER = "com.android.server.wm.KeyguardController";
    private static final String PHONE_WINDOW_MANAGER = "com.android.server.policy.PhoneWindowManager";
    private static final String POWER_MANAGER_BINDER = "com.android.server.power.PowerManagerService$BinderService";
    private static final String POWER_MANAGER_SERVICE = "com.android.server.power.PowerManagerService";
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
            installKeyguardShowingHook(keyguard);
        } catch (Throwable error) {
            Log.e(TAG, "KeyguardController hook installation failed", error);
        }

        try {
            Class<?> policy = Class.forName(PHONE_WINDOW_MANAGER, false, loader);
            installPowerButtonHook(policy);
            installPowerWakeRecoveryHook(policy);
        } catch (Throwable error) {
            Log.e(TAG, "PhoneWindowManager hook installation failed", error);
        }

        try {
            Class<?> powerService = Class.forName(POWER_MANAGER_SERVICE, false, loader);
            installScreenTimeoutHooks(powerService);
            installPowerContinuityHooks(powerService);
        } catch (Throwable error) {
            Log.e(TAG, "PowerManagerService hook installation failed", error);
        }

        try {
            Class<?> binderService = Class.forName(POWER_MANAGER_BINDER, false, loader);
            installInteractiveQueryHooks(binderService);
        } catch (Throwable error) {
            Log.w(TAG, "PowerManager BinderService query hooks unavailable", error);
        }
        Log.i(TAG, "SYSTEM_SERVER_HOOKS_INSTALL_END");
    }

    private void installKeyguardShowingHook(Class<?> keyguardClass) {
        int installed = 0;
        for (Method method : keyguardClass.getDeclaredMethods()) {
            if (!"setKeyguardShown".equals(method.getName()) || method.getParameterCount() != 3) continue;
            try {
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object displayValue = chain.getArg(0);
                    Object showingValue = chain.getArg(1);
                    int displayId = displayValue instanceof Number ? ((Number) displayValue).intValue() : -1;
                    if (displayId == 0 && showingValue instanceof Boolean) {
                        SystemServerState.setKeyguardShowing((Boolean) showingValue, "KeyguardController.setKeyguardShown");
                    }
                    return result;
                });
                installed++;
            } catch (Throwable error) {
                Log.w(TAG, "Could not hook " + method.toGenericString(), error);
            }
        }
        Log.i(TAG, "KeyguardController.setKeyguardShown hooks installed=" + installed);
    }

    private void installScreenTimeoutHooks(Class<?> powerServiceClass) {
        Method timeout = Reflect.findMethod(powerServiceClass, "getScreenOffTimeoutLocked", 2);
        if (timeout != null) {
            deoptimize(timeout);
            hook(timeout).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (RuntimeConfig.enabled() && RuntimeConfig.disableLockscreenTimeout()
                        && SystemServerState.isKeyguardShowing()) {
                    // Large but finite to avoid uptime + Long.MAX_VALUE overflow in PMS scheduling.
                    return 315360000000L; // ten years
                }
                return chain.proceed();
            });
            Log.i(TAG, "Hook installed: PowerManagerService.getScreenOffTimeoutLocked");
        } else {
            Log.w(TAG, "PowerManagerService.getScreenOffTimeoutLocked(long,long) not found");
        }

        Method dimDuration = Reflect.findMethod(powerServiceClass, "getScreenDimDurationLocked", 1);
        if (dimDuration != null) {
            deoptimize(dimDuration);
            hook(dimDuration).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (RuntimeConfig.enabled() && RuntimeConfig.disableLockscreenAutoDim()
                        && SystemServerState.isKeyguardShowing()) return 0L;
                return chain.proceed();
            });
            Log.i(TAG, "Hook installed: PowerManagerService.getScreenDimDurationLocked");
        } else {
            Log.w(TAG, "PowerManagerService.getScreenDimDurationLocked(long) not found");
        }

        Method defaultGroupTimeout = Reflect.findMethod(
                powerServiceClass, "getDefaultGroupScreenOffTimeoutOverrideLocked", 2);
        if (defaultGroupTimeout != null) {
            deoptimize(defaultGroupTimeout);
            hook(defaultGroupTimeout).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (RuntimeConfig.enabled() && RuntimeConfig.disableLockscreenTimeout()
                        && SystemServerState.isKeyguardShowing()) return 315360000000L;
                return chain.proceed();
            });
            Log.i(TAG, "Hook installed: PowerManagerService.getDefaultGroupScreenOffTimeoutOverrideLocked");
        }
    }

    private void installPowerContinuityHooks(Class<?> powerServiceClass) {
        Method goToSleep = Reflect.findMethod(powerServiceClass, "goToSleepInternal", 4);
        if (goToSleep != null) {
            deoptimize(goToSleep);
            hook(goToSleep).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object reasonValue = chain.getArg(2);
                int reason = reasonValue instanceof Number ? ((Number) reasonValue).intValue() : -1;
                Object result = chain.proceed();
                // PowerManager.GO_TO_SLEEP_REASON_POWER_BUTTON == 4.
                if (reason == 4 && RuntimeConfig.enabled() && SystemServerState.isKeyguardShowing()) {
                    PowerContinuityController.acquireForScreenOff();
                }
                return result;
            });
            Log.i(TAG, "Hook installed: PowerManagerService.goToSleepInternal (CPU continuity)");
        } else {
            Log.w(TAG, "PowerManagerService.goToSleepInternal(IntArray,long,int,int) not found");
        }

        Method wakeGroup = Reflect.findMethod(powerServiceClass, "wakePowerGroupLocked", 7);
        if (wakeGroup != null) {
            deoptimize(wakeGroup);
            hook(wakeGroup).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                Object group = chain.getArg(0);
                int groupId = Reflect.invokeInt(group, "getGroupId", -1);
                if (groupId == 0) PowerContinuityController.release();
                return result;
            });
            Log.i(TAG, "Hook installed: PowerManagerService.wakePowerGroupLocked (release CPU continuity)");
        } else {
            Log.w(TAG, "PowerManagerService.wakePowerGroupLocked method not found");
        }
    }

    private void installPowerWakeRecoveryHook(Class<?> policyClass) {
        Method method = Reflect.findMethod(policyClass, "interceptPowerKeyDown", 3);
        if (method == null) {
            Log.w(TAG, "PhoneWindowManager.interceptPowerKeyDown(KeyEvent,boolean,boolean) not found");
            return;
        }
        deoptimize(method);
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object interactiveValue = chain.getArg(1);
            boolean interactive = interactiveValue instanceof Boolean && (Boolean) interactiveValue;
            if (RuntimeConfig.enabled() && RuntimeConfig.powerTakeover()
                    && !interactive && SystemServerState.isKeyguardShowing()) {
                // Clear a stale handled flag so the native wake-from-power-key path can run.
                Reflect.setBooleanField(chain.getThisObject(), "mPowerKeyHandled", false);
                Log.i(TAG, "Power wake recovery: screen-off Power press delegated to native wake path");
            }
            return chain.proceed();
        });
        Log.i(TAG, "Hook installed: PhoneWindowManager.interceptPowerKeyDown wake recovery");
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
            if (displayId == 0) SystemServerState.setKeyguardShowing(showing, "checkKeyguardVisibility");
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
                    boolean keyguardShowing = Reflect.invokeBoolean(controller, "isKeyguardShowing", false, displayId);
                    SystemServerState.setKeyguardShowing(keyguardShowing, "updateKeyguardSleepToken");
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
            if (!awake) {
                Log.i(TAG, "Power takeover: display is off; preserving native wake behavior");
                return chain.proceed();
            }

            Object keyguardDelegate = Reflect.getField(policy, "mKeyguardDelegate");
            boolean keyguardShowing = SystemServerState.isKeyguardShowing()
                    || Reflect.invokeBoolean(keyguardDelegate, "isShowing", false);
            if (keyguardShowing) {
                // Let PhoneWindowManager execute its own configured sleep path. Calling its
                // sleep helper reflectively from inside powerPress caused duplicate policy work
                // on this target ROM and could leave the following wake press in a bad state.
                Log.i(TAG, "Power takeover: locked short press delegated to native powerPress");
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

    private void installSystemUiHooks(ClassLoader loader) {
        RuntimeContext.set(findApplicationContext());
        RuntimeConfig.initialize(RuntimeContext.get());

        installSystemUiStateHooks(loader);
        installSystemUiBlankingHooks(loader);
        installSystemUiBinderHooks(loader);
        installSystemUiBlurHooks(loader);
        installScrimViewHook(loader);
        installLegacyScrimControllerHook(loader);
        SystemUiDecorationController.onConfigChanged();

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
                if (!"bind".equals(method.getName()) || method.getParameterCount() < 1
                        || !ViewGroup.class.isAssignableFrom(method.getParameterTypes()[0])) continue;
                method.setAccessible(true);
                deoptimize(method);
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object root = chain.getArg(0);
                    if (root instanceof View) SystemUiDecorationController.scanViewTree((View) root);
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
                + " (clock, notification stack, status row, indications, shortcuts; swipe/QS/nav kept)");
    }

    private void installSystemUiBinderHooks(ClassLoader loader) {
        int installed = 0;
        try {
            Class<?> keyguardState = Class.forName(KEYGUARD_STATE_CONTROLLER, false, loader);
            for (Method method : keyguardState.getDeclaredMethods()) {
                if (!("setShowing".equals(method.getName()) || "setShowingLocked".equals(method.getName()))
                        || method.getParameterCount() < 1
                        || method.getParameterTypes()[0] != boolean.class) continue;
                try {
                    method.setAccessible(true);
                    deoptimize(method);
                    hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        Object value = chain.getArg(0);
                        if (value instanceof Boolean) {
                            SystemUiDecorationController.onKeyguardShowingChanged((Boolean) value);
                        }
                        return result;
                    });
                    installed++;
                } catch (Throwable error) {
                    Log.w(TAG, "Could not hook keyguard showing method " + method.toGenericString(), error);
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardStateController showing hooks unavailable", error);
        }
        Log.i(TAG, "KeyguardStateController setShowing hooks installed=" + installed);

        try {
            Class<?> clockBinder = Class.forName(
                    "com.android.systemui.keyguard.ui.binder.KeyguardClockViewBinder", false, loader);
            for (Method method : clockBinder.getDeclaredMethods()) {
                if (!("addClockViews".equals(method.getName()) || "applyConstraints".equals(method.getName()))
                        || method.getParameterCount() < 2) continue;
                try {
                    method.setAccessible(true);
                    deoptimize(method);
                    hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        if ("addClockViews".equals(method.getName())) {
                            SystemUiDecorationController.hideClockControllerViews(chain.getArg(0));
                        }
                        Object root = chain.getArg(1);
                        if (root instanceof View) SystemUiDecorationController.scanViewTree((View) root);
                        return result;
                    });
                    installed++;
                } catch (Throwable error) {
                    Log.w(TAG, "Could not hook dynamic clock binder " + method.toGenericString(), error);
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "Dynamic clock binder hooks unavailable", error);
        }

        try {
            Class<?> indicationBinder = Class.forName(
                    "com.android.systemui.keyguard.ui.binder.KeyguardIndicationAreaBinder", false, loader);
            Method bind = Reflect.findMethod(indicationBinder, "bind", 3);
            if (bind != null) {
                deoptimize(bind);
                hook(bind).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object root = chain.getArg(0);
                    if (root instanceof View) SystemUiDecorationController.scanViewTree((View) root);
                    return result;
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardIndicationAreaBinder hook unavailable", error);
        }

        try {
            Class<?> indicationController = Class.forName(
                    "com.android.systemui.statusbar.KeyguardIndicationController", false, loader);
            Method setArea = Reflect.findMethod(indicationController, "setIndicationArea", 1);
            if (setArea != null) {
                deoptimize(setArea);
                hook(setArea).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object area = chain.getArg(0);
                    if (area instanceof View) SystemUiDecorationController.forceHide((View) area);
                    return result;
                });
                installed++;
            }
            for (Method method : indicationController.getDeclaredMethods()) {
                if (!("updateBatteryIndication".equals(method.getName())
                        || "updateIndication".equals(method.getName()))) continue;
                try {
                    method.setAccessible(true);
                    deoptimize(method);
                    hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        // Battery-full ETA and charging messages are rendered in the same
                        // Keyguard indication area; reapply after every battery refresh.
                        SystemUiDecorationController.refreshAll();
                        return result;
                    });
                    installed++;
                } catch (Throwable methodError) {
                    Log.w(TAG, "Could not hook charging indication method " + method.toGenericString(), methodError);
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "KeyguardIndicationController hook unavailable", error);
        }

        try {
            Class<?> notificationBinder = Class.forName(
                    "com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder",
                    false, loader);
            Method bind = Reflect.findMethod(notificationBinder, "bind", 2);
            if (bind != null) {
                deoptimize(bind);
                hook(bind).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    Object container = chain.getArg(0);
                    if (container instanceof View) SystemUiDecorationController.forceHide((View) container);
                    return result;
                });
                installed++;
            }
        } catch (Throwable error) {
            Log.w(TAG, "SharedNotificationContainerBinder hook unavailable", error);
        }

        Log.i(TAG, "SystemUI binder-specific hooks installed=" + installed
                + " (dynamic clock views, indication/battery estimate, notification container)");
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
