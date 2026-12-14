#include <jni.h>
#include <stdio.h>
#include <unistd.h>
#include <SDL.h>
#include <SDL_atomic.h>
#include <SDL_system.h>

static SDL_atomic_t touchModifierState = { 0 };

static void pushKeyEventWithModifiers(
	Uint32 type,
	SDL_Keycode keycode,
	SDL_Keymod additional_modifiers)
{
	SDL_Event event;
	SDL_zero(event);
	event.type = type;
	event.key.type = type;
	event.key.state = (type == SDL_KEYDOWN) ? SDL_PRESSED : SDL_RELEASED;
	event.key.keysym.sym = keycode;
	event.key.keysym.scancode = SDL_GetScancodeFromKey(keycode);
	event.key.keysym.mod = (SDL_Keymod)(
		SDL_GetModState() | SDL_AtomicGet(&touchModifierState) | additional_modifiers);
	if (keycode == SDLK_LESS || keycode == SDLK_GREATER)
	{
		event.key.keysym.scancode = keycode == SDLK_LESS
			? SDL_SCANCODE_COMMA : SDL_SCANCODE_PERIOD;
		event.key.keysym.mod = (SDL_Keymod)(event.key.keysym.mod | KMOD_SHIFT);
	}
	event.key.repeat = 0;

	if (SDL_PushEvent(&event) < 0)
	{
		fprintf(stderr, "Could not queue Android virtual key: %s\n", SDL_GetError());
	}
}

static void pushKeyEvent(Uint32 type, SDL_Keycode keycode)
{
	pushKeyEventWithModifiers(type, keycode, KMOD_NONE);
}

static void pushTextInputEvent(Uint32 codepoint)
{
	SDL_Event event;
	SDL_Window *window;
	char *text;
	int length;

	if (!SDL_IsTextInputActive() || codepoint < 0x20 || codepoint > 0x7e)
		return;

	SDL_zero(event);
	event.type = SDL_TEXTINPUT;
	event.text.type = SDL_TEXTINPUT;
	window = SDL_GetKeyboardFocus();
	if (window)
		event.text.windowID = SDL_GetWindowID(window);
	text = event.text.text;
	text[0] = (char)codepoint;
	text[1] = '\0';
	length = SDL_PushEvent(&event);
	if (length < 0)
	{
		fprintf(stderr, "Could not queue Android virtual text input: %s\n", SDL_GetError());
	}
}

static void pushMouseButtonEvent(Uint32 type, Uint8 button)
{
	extern int mousex;
	extern int mousey;
	extern float screen_zoom;

	SDL_Event event;
	SDL_zero(event);
	event.type = type;
	event.button.type = type;
	event.button.button = button;
	event.button.state = (type == SDL_MOUSEBUTTONDOWN) ? SDL_PRESSED : SDL_RELEASED;
	event.button.x = (Sint32)(mousex * screen_zoom);
	event.button.y = (Sint32)(mousey * screen_zoom);
	event.button.clicks = 1;

	if (SDL_PushEvent(&event) < 0)
	{
		fprintf(stderr, "Could not queue Android virtual mouse button: %s\n", SDL_GetError());
	}
}

JNIEXPORT void JNICALL
Java_org_te4_android_TE4Activity_nativeSetTouchModifiers(
	JNIEnv *env, jclass type, jboolean control, jboolean shift)
{
	(void)env;
	(void)type;
	SDL_Keymod modifiers = KMOD_NONE;
	if (control) modifiers = (SDL_Keymod)(modifiers | KMOD_CTRL);
	if (shift) modifiers = (SDL_Keymod)(modifiers | KMOD_SHIFT);
	SDL_AtomicSet(&touchModifierState, modifiers);
}

JNIEXPORT void JNICALL
Java_org_te4_android_TE4Activity_nativeSendKey(JNIEnv *env, jclass type, jint keycode)
{
	(void)env;
	(void)type;
	if (!SDL_WasInit(SDL_INIT_EVENTS)) return;

	pushKeyEvent(SDL_KEYDOWN, (SDL_Keycode)keycode);
	pushKeyEvent(SDL_KEYUP, (SDL_Keycode)keycode);
}

JNIEXPORT void JNICALL
Java_org_te4_android_TE4Activity_nativeSendKeyWithModifiers(
	JNIEnv *env, jclass type, jint keycode,
	jboolean control, jboolean shift, jboolean alt, jboolean meta,
	jint textCodePoint)
{
	(void)env;
	(void)type;
	if (!SDL_WasInit(SDL_INIT_EVENTS)) return;

	SDL_Keymod modifiers = KMOD_NONE;
	if (control) modifiers = (SDL_Keymod)(modifiers | KMOD_CTRL);
	if (shift) modifiers = (SDL_Keymod)(modifiers | KMOD_SHIFT);
	if (alt) modifiers = (SDL_Keymod)(modifiers | KMOD_ALT);
	if (meta) modifiers = (SDL_Keymod)(modifiers | KMOD_GUI);

	pushKeyEventWithModifiers(SDL_KEYDOWN, (SDL_Keycode)keycode, modifiers);
	pushKeyEventWithModifiers(SDL_KEYUP, (SDL_Keycode)keycode, modifiers);
	pushTextInputEvent((Uint32)textCodePoint);
}

JNIEXPORT void JNICALL
Java_org_te4_android_TE4Activity_nativeSendRightClick(JNIEnv *env, jclass type)
{
	(void)env;
	(void)type;
	if (!SDL_WasInit(SDL_INIT_EVENTS)) return;

	pushMouseButtonEvent(SDL_MOUSEBUTTONDOWN, SDL_BUTTON_RIGHT);
	pushMouseButtonEvent(SDL_MOUSEBUTTONUP, SDL_BUTTON_RIGHT);
}

JNIEXPORT void JNICALL
Java_org_te4_android_TE4Activity_nativeSendLeftClick(JNIEnv *env, jclass type)
{
	(void)env;
	(void)type;
	if (!SDL_WasInit(SDL_INIT_EVENTS)) return;

	pushMouseButtonEvent(SDL_MOUSEBUTTONDOWN, SDL_BUTTON_LEFT);
	pushMouseButtonEvent(SDL_MOUSEBUTTONUP, SDL_BUTTON_LEFT);
}

JNIEXPORT void JNICALL
Java_org_te4_android_TE4Activity_nativeSetTextInput(JNIEnv *env, jclass type, jboolean enabled)
{
	(void)env;
	(void)type;
	if (!SDL_WasInit(SDL_INIT_VIDEO)) return;

	if (enabled) SDL_StartTextInput();
	else SDL_StopTextInput();
}

void TE4AndroidShowTextInput(void)
{
	JNIEnv *env = (JNIEnv *)SDL_AndroidGetJNIEnv();
	jobject activity = SDL_AndroidGetActivity();
	jclass activityClass;
	jmethodID showTextInput;

	if (!env || !activity) {
		fprintf(stderr, "Could not access the Android activity to show the keyboard\n");
		return;
	}

	activityClass = (*env)->GetObjectClass(env, activity);
	if (!activityClass) {
		fprintf(stderr, "Could not resolve the Android activity class\n");
		(*env)->DeleteLocalRef(env, activity);
		return;
	}

	showTextInput = (*env)->GetMethodID(env, activityClass, "showGameTextInput", "()V");
	if (!showTextInput) {
		fprintf(stderr, "Could not resolve showGameTextInput on the Android activity\n");
		if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
		(*env)->DeleteLocalRef(env, activityClass);
		(*env)->DeleteLocalRef(env, activity);
		return;
	}

	(*env)->CallVoidMethod(env, activity, showTextInput);
	if ((*env)->ExceptionCheck(env)) {
		fprintf(stderr, "Could not show the Android keyboard\n");
		(*env)->ExceptionDescribe(env);
		(*env)->ExceptionClear(env);
	}

	(*env)->DeleteLocalRef(env, activityClass);
	(*env)->DeleteLocalRef(env, activity);
}

void TE4AndroidSetDlcButtonVisible(int visible)
{
	JNIEnv *env = (JNIEnv *)SDL_AndroidGetJNIEnv();
	jobject activity = SDL_AndroidGetActivity();
	jclass activityClass;
	jmethodID setVisibility;

	if (!env || !activity) {
		fprintf(stderr, "Could not access the Android activity for DLC button visibility\n");
		return;
	}

	activityClass = (*env)->GetObjectClass(env, activity);
	if (!activityClass) {
		fprintf(stderr, "Could not resolve the Android activity class\n");
		(*env)->DeleteLocalRef(env, activity);
		return;
	}

	setVisibility = (*env)->GetMethodID(env, activityClass,
			"setDlcButtonVisible", "(Z)V");
	if (!setVisibility) {
		fprintf(stderr, "Could not resolve setDlcButtonVisible on the Android activity\n");
		if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
		(*env)->DeleteLocalRef(env, activityClass);
		(*env)->DeleteLocalRef(env, activity);
		return;
	}

	(*env)->CallVoidMethod(env, activity, setVisibility,
			visible ? JNI_TRUE : JNI_FALSE);
	if ((*env)->ExceptionCheck(env)) {
		fprintf(stderr, "Could not update Android DLC button visibility\n");
		(*env)->ExceptionDescribe(env);
		(*env)->ExceptionClear(env);
	}

	(*env)->DeleteLocalRef(env, activityClass);
	(*env)->DeleteLocalRef(env, activity);
}

JNIEXPORT jboolean JNICALL
Java_org_te4_android_TE4Activity_nativeRedirectLog(JNIEnv *env, jclass type, jint fd)
{
	(void)env;
	(void)type;
	if (fd < 0) return JNI_FALSE;

	fflush(stdout);
	fflush(stderr);
	if (dup2(fd, STDOUT_FILENO) < 0 || dup2(fd, STDERR_FILENO) < 0)
		return JNI_FALSE;
	if (setvbuf(stdout, NULL, _IONBF, 0) != 0
		|| setvbuf(stderr, NULL, _IONBF, 0) != 0)
		return JNI_FALSE;

	return JNI_TRUE;
}
