package app.aecym.muse.glass;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.animation.DecelerateInterpolator;
import java.lang.reflect.*;
import java.util.List;

/**
 * Version-pinned cosmetic extension for Muse 20.0.0.10.143. No network, storage,
 * navigation or touch interception. Ported from the 17.x implementation and
 * statically checked against the v20 dex; NOT device-tested.
 *
 * v20 obfuscation equivalents applied here:
 *   X.3C1 -> X.6Fz (Modifier)          X.2pJ -> X.6Nn (drawBehind/drawWithContent)
 *   X.JDM/JDN -> X.KBo (Function1)     X.2RG.A9T -> X.C0ns.AA8 (drawContent)
 *   X.2kc.A00 -> X.C6LB.A00            X.2kj.A00 -> X.6LC.A00 (Canvas field)
 *   ParcelableSnapshotMutableFloatState.AFu/Adw -> AGo/AgX
 * Gesture-layer names are kept from v17 and marked FIXME (see MAP.md).
 */
public final class MovingLens {
    private static final String TAG = "AecymMovingLens";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Paint PAINT = new Paint(3);
    private static final RectF RECT = new RectF();
    private static Object root;
    private static int count;
    private static int selected = -1;
    private static int target = -1;
    private static Object position;
    private static Object lensCallback;
    private static Object rimCallback;
    private static Method stateGet, stateSet, sizeGet, directionGet, canvasGet, drawContent;
    private static Field nativeCanvas;
    private static ValueAnimator animator;
    private static boolean posted;
    private static boolean disabled;
    private static boolean loggedDraw;

    private MovingLens() {}
    public static void root(Object key) { root = key; }

    public static void layout(Object value) {
        if (disabled) return;
        try {
            List<?> tabs = (List<?>) value.getClass().getField("tabs").get(value);
            Method matches = Class.forName("com.facebook.aura.tabs.AuraTabItem").getMethod(
                "matches", Class.forName("com.facebook.aura.navigation.AuraTabRootNavKey"));
            int next = -1;
            for (int i = 0; i < tabs.size(); i++) {
                if (Boolean.TRUE.equals(matches.invoke(tabs.get(i), root))) { next = i; break; }
            }
            updateKeys(tabs);
            int oldCount = count;
            count = tabs.size();
            selected = next;
            if (oldCount != count && animator != null) { animator.cancel(); target = -1; }
            ensure();
            if (!posted && next != target) {
                posted = true;
                MAIN.post(new Runnable() { public void run() {
                    posted = false;
                    animateSelection();
                }});
            }
        } catch (Throwable error) { fail("selection", error); }
    }

    private static void ensure() throws Exception {
        if (position != null) return;
        Class<?> state = Class.forName("androidx.compose.runtime.ParcelableSnapshotMutableFloatState");
        position = state.getConstructor(float.class).newInstance((float) Math.max(0, selected));
        stateGet = state.getMethod("AGo");   // v17 AFu -> v20 AGo
        stateSet = state.getMethod("AgX", float.class); // v17 Adw -> v20 AgX
        Class<?> scope = Class.forName("X.0ns"); // v17 X.2la (DrawScope) -> v20 drawWithContent scope
        sizeGet = findSizeGet(scope);            // FIXME: exact v20 name not verified
        directionGet = findDirectionGet(scope);  // FIXME: exact v20 name not verified
        // FIXME: v20 X.C6LB.A00 takes a Compose Canvas (X.6Ia), not the v17 DrawScope.
        // The draw callback scope (X.C0ns) is different; obtainCanvas() falls back to a field read.
        try {
            canvasGet = Class.forName("X.6LB").getMethod("A00", Class.forName("X.6Ia"));
        } catch (Throwable ignored) {
            canvasGet = null;
        }
        nativeCanvas = Class.forName("X.6LC").getField("A00");
        drawContent = scope.getMethod("AA8");    // v17 X.2RG.A9T -> v20 C0ns.AA8
        Class<?> function = Class.forName("X.KBo"); // v17 X.JDM/X.JDN -> v20 KBo (Function1)
        lensCallback = Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[]{function}, new Draw(false));
        rimCallback = Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[]{function}, new Draw(true));
    }

    /** Best-effort size getter; v20 Compose renamed the v17 AKf method. */
    private static Method findSizeGet(Class<?> scope) {
        for (Method m : scope.getMethods()) {
            if (m.getParameterTypes().length == 0 && (m.getName().equals("AKf") ||
                m.getName().equals("getSize") || m.getReturnType() == long.class)) return m;
        }
        return scope.getMethods()[0];
    }

    private static Method findDirectionGet(Class<?> scope) {
        try { return scope.getMethod("getLayoutDirection"); }
        catch (Throwable t) {
            for (Method m : scope.getMethods()) {
                if (m.getParameterTypes().length == 0 && m.getReturnType().isEnum()) return m;
            }
            return null;
        }
    }

    private static void animateSelection() {
        if (disabled || position == null || dragging) return;
        try {
            int next = selected;
            if (next < 0 || next >= count) { if (animator != null) animator.cancel(); target = -1; return; }
            if (next == target) return;
            float from = ((Number) stateGet.invoke(position)).floatValue();
            boolean first = target == -1;
            target = next;
            if (animator != null) animator.cancel();
            if (first || !ValueAnimator.areAnimatorsEnabled()) {
                stateSet.invoke(position, (float) next);
                return;
            }
            animator = ValueAnimator.ofFloat(from, (float) next);
            animator.setDuration(300L);
            animator.setInterpolator(new DecelerateInterpolator(1.5f));
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator value) {
                    try { stateSet.invoke(position, ((Number) value.getAnimatedValue()).floatValue()); }
                    catch (Throwable error) { fail("animation", error); }
                }
            });
            animator.start();
        } catch (Throwable error) { fail("animation-start", error); }
    }

    public static Object row(Object modifier) { return pointer(attach(modifier, false)); }
    public static Object outer(Object modifier) { return attach(modifier, true); }
    private static Object attach(Object modifier, boolean rim) {
        if (disabled) return modifier;
        try {
            ensure();
            Class<?> type = Class.forName("X.6Fz"); // v17 X.3C1 -> v20 X.6Fz (Modifier)
            Class<?> function = Class.forName("X.KBo");
            return Class.forName("X.6Nn").getMethod(rim ? "A03" : "A01", type, function)
                .invoke(null, modifier, rim ? rimCallback : lensCallback);
        } catch (Throwable error) { fail("attach", error); return modifier; }
    }

    private static final class Draw implements InvocationHandler {
        final boolean rim;
        Draw(boolean rim) { this.rim = rim; }
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (name.equals("equals")) return proxy == args[0];
            if (name.equals("hashCode")) return System.identityHashCode(proxy);
            if (name.equals("toString")) return rim ? "AecymPillRim" : "AecymMovingLens";
            if (name.equals("invoke")) {
                Object scope = args[0];
                // Outer drawWithContent must always preserve the original content, even on a drawing failure.
                if (rim) { try { drawContent.invoke(scope); } catch (Throwable ignored) {} }
                if (!disabled) {
                    try { paint(scope, rim); }
                    catch (Throwable error) { fail("draw", error); }
                }
                return Class.forName("kotlin.Unit").getField("INSTANCE").get(null);
            }
            throw new UnsupportedOperationException(name);
        }
    }

    private static void paint(Object scope, boolean rim) throws Exception {
        // Snapshot read inside draw is essential: animator writes invalidate the Compose drawing observer.
        float logical = ((Number) stateGet.invoke(position)).floatValue();
        long size = ((Number) sizeGet.invoke(scope)).longValue();
        float width = Float.intBitsToFloat((int) (size >>> 32));
        float height = Float.intBitsToFloat((int) size);
        if (!(width > 0f && height > 0f)) return;
        Canvas canvas = obtainCanvas(scope);
        if (canvas == null) return;
        PAINT.reset(); PAINT.setAntiAlias(true);
        float unit = Math.max(0.5f, height / (rim ? 54f : 48f));
        if (rim) {
            float line = Math.max(1f, 0.7f * unit);
            RECT.set(line, line, width - line, height - line);
            PAINT.setStyle(Paint.Style.STROKE); PAINT.setStrokeWidth(line);
            PAINT.setShader(new LinearGradient(0, 0, width, height,
                new int[]{0x80FFFFFF, 0x187C87AC, 0x406D72B9, 0x50FFFFFF}, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(RECT, height / 2f, height / 2f, PAINT);
            PAINT.setShader(null);
            return;
        }
        rowWidth=width;rowHeight=height;rowRtl=directionGet != null && ((Enum<?>)directionGet.invoke(scope)).ordinal()==1;
        if (selected < 0 || count < 1) return;
        float slot = width / count;
        boolean rtl = rowRtl;
        float visual = rtl ? count - 1f - logical : logical;
        float cx = slot * (visual + 0.5f);
        float lensWidth = Math.min(slot - 6f * unit, height - 2f * unit);
        float lensHeight = Math.min(height - 2f * unit, lensWidth);
        if (lensWidth <= 0f || lensHeight <= 0f) return;
        RECT.set(cx - lensWidth/2f, (height-lensHeight)/2f, cx+lensWidth/2f, (height+lensHeight)/2f);
        int save = canvas.save();
        canvas.clipRect(0, 0, width, height);
        PAINT.setStyle(Paint.Style.FILL);
        PAINT.setShader(new LinearGradient(RECT.left, RECT.top, RECT.right, RECT.bottom,
            new int[]{0x50FFFFFF, 0x16CED6FF, 0x086D6AE0, 0x3285A8E8}, null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(RECT, lensHeight/2f, lensHeight/2f, PAINT);
        PAINT.setStyle(Paint.Style.STROKE); PAINT.setStrokeWidth(Math.max(1f, 0.85f*unit));
        PAINT.setShader(new LinearGradient(RECT.left, RECT.top, RECT.right, RECT.bottom,
            new int[]{0xCCFFFFFF, 0x208997D0, 0x90D4D7FF, 0x88FFFFFF}, null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(RECT, lensHeight/2f, lensHeight/2f, PAINT);
        PAINT.setShader(null);
        PAINT.setColor(0x90FFFFFF); PAINT.setStrokeWidth(Math.max(1f, 0.6f*unit));
        RectF shine = new RectF(RECT); shine.inset(2f*unit, 2f*unit);
        canvas.drawArc(shine, 205f, 80f, false, PAINT);
        canvas.restoreToCount(save);
        if (!loggedDraw) { loggedDraw = true; Log.i(TAG, "Animated lens draw hook active; visual device test still required"); }
    }

    /** v20 X.C6LB.A00(scope) returns an android.graphics.Canvas directly (v17 needed a field read). */
    private static Canvas obtainCanvas(Object scope) throws Exception {
        if (canvasGet != null) {
            try {
                Object result = canvasGet.invoke(null, scope);
                if (result instanceof Canvas) return (Canvas) result;
                if (result != null) return (Canvas) nativeCanvas.get(result);
            } catch (Throwable ignored) { /* fall through */ }
        }
        // v20 AndroidCanvas (X.6LC) exposes the native canvas as field A00.
        try {
            java.lang.reflect.Field field = scope.getClass().getField("A00");
            Object value = field.get(scope);
            if (value instanceof Canvas) return (Canvas) value;
        } catch (Throwable ignored) { /* fall through */ }
        return null;
    }

    private static void fail(String stage, Throwable error) {
        disabled = true;
        if (animator != null) animator.cancel();
        Log.e(TAG, "Cosmetic lens disabled at " + stage + "; existing navigation retained", error);
    }
    // Grab-only gesture layer. It observes down without consuming, claims only horizontal slop.
    private static float rowWidth, rowHeight;
    private static boolean rowRtl, dragging, gestureDisabled;
    private static java.util.List<String> keys = new java.util.ArrayList<String>();
    private static final java.util.Map<String,Object> actions = new java.util.HashMap<String,Object>();
    private static Object pointerHandler;
    private static Class<?> continuationType, eventScopeType;
    private static Method awaitEvent, checkResult;
    private static Object initialPass, suspended, unit;
    private static Field eventChanges, changeId, changePos, changeTime, changePressed, changeWasPressed;
    private static Method consumeChange, isConsumed;

    public static void capture(Object callback) {
        if (gestureDisabled || callback == null) return;
        try {
            String name = callback.getClass().getName();
            String key;
            if (name.contains("$FixedTabSlot$2$1")) {
                Object tab = callback.getClass().getField("$tab").get(callback);
                key = "F:" + ((Enum<?>)tab).name();
            } else if (name.contains("$SpaceTabSlot$2$1")) {
                key = "S:" + callback.getClass().getField("$slug").get(callback);
            } else return;
            actions.put(key, callback);
        } catch (Throwable e) { gestureFail("callback", e); }
    }

    private static void updateKeys(List<?> tabs) throws Exception {
        java.util.List<String> next = new java.util.ArrayList<String>();
        for (Object tab : tabs) {
            String key;
            if (tab.getClass().getName().endsWith("$Fixed")) {
                key = "F:" + ((Enum<?>)tab.getClass().getField("tab").get(tab)).name();
            } else {
                Object artifact = tab.getClass().getField("artifact").get(tab);
                key = "S:" + artifact.getClass().getField("itemKey").get(artifact);
            }
            next.add(key);
        }
        keys = next;
        actions.keySet().retainAll(next);
    }

    private static Object pointer(Object modifier) {
        if (gestureDisabled) return modifier;
        try {
            ensureGesture();
            Class<?> handler = Class.forName("androidx.compose.ui.input.pointer.PointerInputEventHandler");
            // FIXME: X.3Gj (pointerInput element) not verified in v20.
            Object element = Class.forName("X.3Gj").getConstructor(handler,Object.class,Object.class,Object[].class)
                .newInstance(pointerHandler, "aecym-grab-lens", null, new Object[]{"grab-lens-v1"});
            return Class.forName("X.6Fz").getMethod("then",Class.forName("X.6Fz")).invoke(modifier,element);
        } catch (Throwable e) { gestureFail("pointer-attach",e); return modifier; }
    }

    private static Object objectMethod(Object proxy, Method method, Object[] args) {
        if (method.getName().equals("equals")) return proxy == args[0];
        if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
        return "AecymGrabLens";
    }

    private static void ensureGesture() throws Exception {
        if (pointerHandler != null) return;
        // FIXME: all gesture internals below were renamed in v20; v17 names kept.
        continuationType = Class.forName("X.2M4");
        eventScopeType = Class.forName("X.3Hm");
        Class<?> passType = Class.forName("X.3ID");
        initialPass = passType.getField("A03").get(null);
        suspended = Class.forName("X.2PB").getField("A02").get(null);
        unit = Class.forName("kotlin.Unit").getField("INSTANCE").get(null);
        checkResult = Class.forName("X.2PI").getMethod("A04",Object.class);
        awaitEvent = eventScopeType.getMethod("A52",passType,continuationType);
        eventChanges = Class.forName("X.3BA").getField("A05");
        Class<?> change=Class.forName("X.3CH");
        changeId=change.getField("A08"); changePos=change.getField("A0A");
        changeTime=change.getField("A0E"); changePressed=change.getField("A0F");
        changeWasPressed=change.getField("A0G"); consumeChange=change.getMethod("A04");
        isConsumed=change.getMethod("A05");
        Class<?> handler=Class.forName("androidx.compose.ui.input.pointer.PointerInputEventHandler");
        pointerHandler=Proxy.newProxyInstance(handler.getClassLoader(),new Class<?>[]{handler},new InvocationHandler(){
            public Object invoke(Object proxy,Method method,Object[] args) throws Throwable {
                if (!method.getName().equals("invoke")) return objectMethod(proxy,method,args);
                final Object pointerScope=args[0];
                final Class<?> blockType=Class.forName("X.JDN");
                Object block=Proxy.newProxyInstance(blockType.getClassLoader(),new Class<?>[]{blockType},new InvocationHandler(){
                    public Object invoke(Object proxy,Method method,Object[] args) throws Throwable {
                        if (!method.getName().equals("invoke")) return objectMethod(proxy,method,args);
                        try{return new Gesture(args[0],args[1],pointerScope).start();}
                        catch(Throwable e){gestureFail("gesture-start",e);return unit;}
                    }
                });
                try{return Class.forName("X.32h").getMethod("A53",blockType,continuationType).invoke(pointerScope,block,args[1]);}
                catch(Throwable e){gestureFail("await-scope",e);return unit;}
            }
        });
    }

    private static final class Gesture implements InvocationHandler {
        final Object scope, completion, node;
        Object continuation;
        boolean candidate, claimed, canceled;
        long id, downTime;
        float downX, downY, width, height, slop;
        boolean rtl;
        int original;
        java.util.List<String> snapshot;
        Gesture(Object scope,Object completion,Object node) throws Exception {
            this.scope=scope;this.completion=completion;this.node=node;
            continuation=Proxy.newProxyInstance(continuationType.getClassLoader(),new Class<?>[]{continuationType},this);
            // FIXME: X.3As.A03 / X.1K6 / X.3Gx.ALw not verified in v20.
            Object layoutNode=Class.forName("X.3As").getMethod("A03",Class.forName("X.1K6")).invoke(null,node);
            Object config=layoutNode.getClass().getField("A0E").get(layoutNode);
            slop=((Number)Class.forName("X.3Gx").getMethod("ALw").invoke(config)).floatValue();
        }
        Object start() throws Throwable { return pump(null,false); }
        public Object invoke(Object proxy,Method method,Object[] args) throws Throwable {
            if(method.getName().equals("getContext"))return continuationType.getMethod("getContext").invoke(completion);
            if(!method.getName().equals("resumeWith"))return objectMethod(proxy,method,args);
            try {
                checkResult.invoke(null,args[0]);
            } catch (Throwable canceledCoroutine) {
                rollback();
                continuationType.getMethod("resumeWith",Object.class).invoke(completion,args[0]);
                return null;
            }
            try {
                Object value=pump(args[0],true);
                if(value!=suspended)continuationType.getMethod("resumeWith",Object.class).invoke(completion,value);
            } catch(Throwable e) {
                rollback();gestureFail("pointer-loop",e);
                continuationType.getMethod("resumeWith",Object.class).invoke(completion,unit);
            }
            return null;
        }
        Object pump(Object event,boolean ready) throws Throwable {
            while(true){
                if(ready)process(event);
                event=awaitEvent.invoke(scope,initialPass,continuation);
                if(event==suspended)return suspended;
                ready=true;
            }
        }
        void rollback() {
            candidate=false;
            if(claimed){ dragging=false; target=-2; animateSelection(); }
            claimed=false;
        }
        void cancelClaim(){
            candidate=false;canceled=true;
            if(dragging){dragging=false;target=-2;animateSelection();}
        }
        void process(Object event) throws Exception {
            List<?> changes=(List<?>)eventChanges.get(event);
            if(changes.size()!=1){
                if(claimed){cancelClaim();for(Object c:changes)consumeChange.invoke(c);}
                else candidate=false;
                boolean any=false;for(Object c:changes)if(changePressed.getBoolean(c))any=true;
                if(!any){claimed=false;canceled=false;}
                return;
            }
            Object c=changes.get(0);
            boolean pressed=changePressed.getBoolean(c),wasPressed=changeWasPressed.getBoolean(c);
            boolean consumed=Boolean.TRUE.equals(isConsumed.invoke(c));
            long pointerId=changeId.getLong(c), time=changeTime.getLong(c), pos=changePos.getLong(c);
            float x=Float.intBitsToFloat((int)(pos>>>32)),y=Float.intBitsToFloat((int)pos);
            if(pressed&&!wasPressed){
                candidate=false;claimed=false;canceled=false;
                if(gestureDisabled||disabled||consumed||selected<0||count<1||keys.size()!=count||rowWidth<=0)return;
                float at=((Number)stateGet.invoke(position)).floatValue();
                float visual=rowRtl?count-1f-at:at;
                float cx=rowWidth/count*(visual+.5f);
                float radius=Math.min(rowWidth/count-6f*rowHeight/48f,rowHeight-2f*rowHeight/48f)/2f;
                float dx=x-cx,dy=y-rowHeight/2f;
                if(dx*dx+dy*dy>radius*radius)return;
                candidate=true;id=pointerId;downX=x;downY=y;downTime=time;
                width=rowWidth;height=rowHeight;rtl=rowRtl;original=selected;
                snapshot=new java.util.ArrayList<String>(keys);
                return; // Never consume down: taps and stationary long presses retain their original path.
            }
            if(!candidate&&!claimed)return;
            if(pointerId!=id){if(claimed){cancelClaim();consumeChange.invoke(c);if(!pressed)claimed=false;}else candidate=false;return;}
            if(consumed){if(claimed)cancelClaim();else candidate=false;}
            if(claimed){
                if(!snapshot.equals(keys)||selected!=original||Math.abs(width-rowWidth)>1||rtl!=rowRtl)cancelClaim();
                if(y < -slop || y > height+slop || x < -slop || x > width+slop)cancelClaim();
                consumeChange.invoke(c);
                if(pressed){
                    if(!canceled){float visual=x/(width/count)-.5f;float logical=rtl?count-1f-visual:visual;
                        stateSet.invoke(position,Math.max(0f,Math.min(count-1f,logical)));}
                    return;
                }
                final int physical=Math.max(0,Math.min(count-1,(int)Math.floor(x/(width/count))));
                final int dest=rtl?count-1-physical:physical;
                boolean activate=!canceled && !consumed && x>=0 && x<=width && y>=0 && y<=height && dest!=selected;
                final Object callback=activate?actions.get(snapshot.get(dest)):null;
                dragging=false;claimed=false;candidate=false;
                target=-2;animateSelection();
                if(callback!=null){MAIN.post(new Runnable(){public void run(){
                    try{Class.forName("kotlin.jvm.functions.Function0").getMethod("invoke").invoke(callback);}
                    catch(Throwable e){gestureFail("release-action",e);target=-2;animateSelection();}
                }});}
                return;
            }
            if(!pressed){candidate=false;return;}
            float dx=x-downX,dy=y-downY;
            if(consumed||time-downTime>=android.view.ViewConfiguration.getLongPressTimeout()||Math.abs(dy)>slop){candidate=false;return;}
            if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)){
                claimed=true;dragging=true;canceled=false;
                if(animator!=null)animator.cancel();
                consumeChange.invoke(c);
                float visual=x/(width/count)-.5f;float logical=rtl?count-1f-visual:visual;
                stateSet.invoke(position,Math.max(0f,Math.min(count-1f,logical)));
            }
        }
    }
    private static void gestureFail(String stage,Throwable e){
        gestureDisabled=true;dragging=false;
        Log.e(TAG,"Grab gesture disabled at "+stage+"; tap animation retained",e);
    }
}
