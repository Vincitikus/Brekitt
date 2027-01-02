/*
 * Brekitt's own controllers, for emulators that take no players from other apps.
 *
 * Runs beside the app with the rights of Android's debugging shell. It hides the real controllers and
 * makes one of its own for each player, always the same ones in the same order, and passes the
 * buttons on. Nothing is left behind: all of it goes back once the program ends.
 *
 * It is told what to do over a connection on this device only, and listens to nobody who does not
 * know the word it was started with. One command a line:
 *   list                         all input devices: node <path> <1 for a controller>, then what Android knows of
 *                                them: info <Path, Descriptor or KeyLayoutFile>: <value>
 *   layout <file>                what the buttons of a device are called: layout <line>
 *   play <n> <spare>             makes controllers for players 1 to n. Spare makes one more first, see [spare]
 *   only <n>                     makes the controller for player n and no other
 *   take <path> <player> <map>.. hides a device and passes it on to a player, or to nobody for player 0. 2+3 is both
 *   free <path>                  shows a device again
 *   first <ms>                   for so long, a press of a later player has the earlier ones press first
 *   speak                        one short press on every controller, in order
 *   stop                         everything back to how it was
 *   quit                         the same, and ends the program
 * A map is <k or a><code from>><k or a><code to>, for an axis that turns a button's press into a way
 * followed by :<1 or -1>, and by :-1 for an axis that runs the other way.
 */
#include <arpa/inet.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <initializer_list>
#include <linux/input.h>
#include <linux/uinput.h>
#include <poll.h>
#include <signal.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

static const int Version = 3;
static const int MostPlayers = 8;
static const int MostDevices = 16;
/** Xbox controllers of different kinds: Android takes two of the same kind for one. It knows the buttons of all of these. */
static const int Kinds[MostPlayers] = {0x02a1, 0x02d1, 0x02dd, 0x02e3, 0x02ea, 0x0b12, 0x028f, 0x028e};
static const int SpareKind = 0x0291;

struct Map { int fromType, from, toType, to, way; };
struct Axis { int low, high; };
struct Real {
  char path[64]; int fd; int player; int also; bool hidden; long long since;
  Map maps[64]; int count; Axis axes[ABS_CNT];
  /** Whether the axis of the left and right trigger was seen moving. Some devices list one that stays still and only send the button. */
  bool pulls[2];
};
struct Own { int fd; };

static Real reals[MostDevices]; static int realCount = 0;
static Own owns[MostPlayers]; static int ownCount = 0;
static int spareFd = -1, server = -1, client = -1;
static long long speakUntil = 0, spokeAt = 0;
/** Someone pressed a button since [speakUntil] was set, so the order is known from their presses. */
static bool pressed = false;
static volatile sig_atomic_t ending = 0;

static long long now() { timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1000LL + t.tv_nsec / 1000000; }
static bool bit(const unsigned char* b, int n) { return b[n / 8] >> (n % 8) & 1; }

static void say(const char* format, ...) __attribute__((format(printf, 1, 2)));
static void say(const char* format, ...) {
  if (client < 0) return;
  char line[512]; va_list list; va_start(list, format); int n = vsnprintf(line, sizeof line - 1, format, list); va_end(list);
  if (n > (int)sizeof line - 2) n = sizeof line - 2;
  line[n++] = '\n'; (void)!send(client, line, n, MSG_NOSIGNAL | MSG_DONTWAIT);
}

static void put(int fd, int type, int code, int value) { input_event e{}; e.type = type; e.code = code; e.value = value; (void)!write(fd, &e, sizeof e); }
static void flush(int fd) { put(fd, EV_SYN, SYN_REPORT, 0); }

static int make(const char* name, int kind) {
  int fd = open("/dev/uinput", O_RDWR | O_NONBLOCK | O_CLOEXEC);
  if (fd < 0) return -1;
  for (int t : {EV_KEY, EV_ABS, EV_FF, EV_SYN}) ioctl(fd, UI_SET_EVBIT, t);
  for (int k : {BTN_SOUTH, BTN_EAST, BTN_NORTH, BTN_WEST, BTN_TL, BTN_TR, BTN_SELECT, BTN_START, BTN_MODE, BTN_THUMBL, BTN_THUMBR}) ioctl(fd, UI_SET_KEYBIT, k);
  ioctl(fd, UI_SET_FFBIT, FF_RUMBLE);
  for (int a : {ABS_X, ABS_Y, ABS_RX, ABS_RY, ABS_Z, ABS_RZ, ABS_HAT0X, ABS_HAT0Y}) {
    bool hat = a >= ABS_HAT0X, trigger = a == ABS_Z || a == ABS_RZ;
    uinput_abs_setup s{}; s.code = a;
    s.absinfo.minimum = hat ? -1 : trigger ? 0 : -32768; s.absinfo.maximum = hat ? 1 : trigger ? 1023 : 32767;
    ioctl(fd, UI_ABS_SETUP, &s);
  }
  uinput_setup s{}; s.id.bustype = BUS_USB; s.id.vendor = 0x045e; s.id.product = kind; s.id.version = 1; s.ff_effects_max = 16;
  strncpy(s.name, name, sizeof s.name - 1);
  if (ioctl(fd, UI_DEV_SETUP, &s) < 0 || ioctl(fd, UI_DEV_CREATE) < 0) { close(fd); return -1; }
  return fd;
}
static void unmake(int& fd) { if (fd >= 0) { ioctl(fd, UI_DEV_DESTROY); close(fd); fd = -1; } }

static Axis rangeOf(int axis) { return axis >= ABS_HAT0X ? Axis{-1, 1} : axis == ABS_Z || axis == ABS_RZ ? Axis{0, 1023} : Axis{-32768, 32767}; }

static void speak(int upTo) {
  // The left stick's button: nearly nothing listens to it while a game starts.
  for (int i = 0; i < upTo; i++) { put(owns[i].fd, EV_KEY, BTN_THUMBL, 1); flush(owns[i].fd); usleep(40000); put(owns[i].fd, EV_KEY, BTN_THUMBL, 0); flush(owns[i].fd); usleep(20000); }
  spokeAt = now();
}

/** Whether [e] is more than a stick's trembling: its directional pad, or a stick or trigger near its end. */
static bool moved(const Axis& a, const input_event& e) {
  if (e.code >= ABS_HAT0X && e.code <= ABS_HAT3Y) return e.value != 0;
  // A trigger may rest at the low end, so only the high end counts for sure.
  return a.high > a.low && (double)(e.value - a.low) / (a.high - a.low) > 0.8;
}

/** Passes one event of [r] on. */
static void passTo(Real& r, int player, const input_event& e) {
  if (player < 1 || player > ownCount) return;
  int out = owns[player - 1].fd;
  if (e.type == EV_SYN) { if (e.code == SYN_REPORT) flush(out); return; }
  if (e.type != EV_KEY && e.type != EV_ABS) return;
  // Emulators count by who presses first, so the players before this one have to be first.
  if (player > 1 && now() < speakUntil && now() - spokeAt > 5000 && (e.type == EV_KEY ? e.value == 1 : moved(r.axes[e.code], e))) speak(player - 1);
  if (e.type == EV_KEY && e.value == 1) pressed = true;
  for (int i = 0; i < r.count; i++) {
    const Map& m = r.maps[i];
    if (m.fromType != e.type || m.from != e.code) continue;
    if (e.type == EV_KEY) {
      if (e.value == 2) continue;
      if (m.toType == EV_KEY) put(out, EV_KEY, m.to, e.value);
      else if ((m.to == ABS_Z && r.pulls[0]) || (m.to == ABS_RZ && r.pulls[1])) continue;
      else { Axis to = rangeOf(m.to); put(out, EV_ABS, m.to, !e.value ? 0 : m.way < 0 ? to.low : to.high); }
    } else {
      Axis from = r.axes[e.code];
      if (from.high <= from.low) continue;
      double part = (double)(e.value - from.low) / (from.high - from.low);
      if (m.way < 0) part = 1 - part;
      if (m.toType == EV_KEY) { put(out, EV_KEY, m.to, part > 0.5); continue; }
      if (part > 0.05 && m.to == ABS_Z) r.pulls[0] = true;
      if (part > 0.05 && m.to == ABS_RZ) r.pulls[1] = true;
      Axis to = rangeOf(m.to);
      int value = to.low + (int)(part * (to.high - to.low) + 0.5);
      if (m.to >= ABS_HAT0X) value = part < 0.25 ? -1 : part > 0.75 ? 1 : 0;
      put(out, EV_ABS, m.to, value);
    }
  }
}

static void pass(Real& r, const input_event& e) { passTo(r, r.player, e); if (r.also) passTo(r, r.also, e); }

/** Lets go of everything on a player's controller, so that no button stays down when its real one goes. */
static void letGo(int player) {
  if (player < 1 || player > ownCount) return;
  int out = owns[player - 1].fd;
  for (int k : {BTN_SOUTH, BTN_EAST, BTN_NORTH, BTN_WEST, BTN_TL, BTN_TR, BTN_SELECT, BTN_START, BTN_MODE, BTN_THUMBL, BTN_THUMBR}) put(out, EV_KEY, k, 0);
  for (int a : {ABS_X, ABS_Y, ABS_RX, ABS_RY, ABS_Z, ABS_RZ, ABS_HAT0X, ABS_HAT0Y}) put(out, EV_ABS, a, 0);
  flush(out);
}

static void drop(int at) {
  Real& r = reals[at]; int player = r.player, also = r.also;
  if (r.hidden) ioctl(r.fd, EVIOCGRAB, 0);
  close(r.fd); reals[at] = reals[--realCount]; letGo(player); letGo(also);
}

static void stopAll() {
  while (realCount) drop(realCount - 1);
  for (int i = 0; i < ownCount; i++) unmake(owns[i].fd);
  ownCount = 0; unmake(spareFd);
}

/** Hides [r] once nothing is held on it: Android would take a button that is down for one that is held from then on. */
static void hide(Real& r) {
  unsigned char keys[KEY_MAX / 8 + 1] = {}; ioctl(r.fd, EVIOCGKEY(sizeof keys), keys);
  bool held = false; for (unsigned char b : keys) if (b) held = true;
  if (held && now() - r.since < 2000) return;
  if (ioctl(r.fd, EVIOCGRAB, 1) < 0) { say("failed %s %s", r.path, strerror(errno)); r.hidden = true; return; }
  r.hidden = true; input_event e; while (read(r.fd, &e, sizeof e) > 0) {}
  // Where the sticks are right now; they only tell when they move.
  for (int i = 0; i < r.count; i++) if (r.maps[i].fromType == EV_ABS) { input_absinfo a{}; if (!ioctl(r.fd, EVIOCGABS(r.maps[i].from), &a)) { input_event now{}; now.type = EV_ABS; now.code = r.maps[i].from; now.value = a.value; pass(r, now); } }
  for (int player : {r.player, r.also}) if (player >= 1 && player <= ownCount) flush(owns[player - 1].fd);
  say("taken %s", r.path);
}

static void take(char* words) {
  char* path = strtok(words, " "); char* player = strtok(nullptr, " ");
  if (!path || !player || strncmp(path, "/dev/input/event", 16)) return;
  Real* r = nullptr;
  for (int i = 0; i < realCount; i++) if (!strcmp(reals[i].path, path)) r = &reals[i];
  if (r) { letGo(r->player); letGo(r->also); }
  else {
    if (realCount == MostDevices) return;
    int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) { say("failed %s %s", path, strerror(errno)); return; }
    r = &reals[realCount++]; *r = Real{}; r->fd = fd; r->since = now(); snprintf(r->path, sizeof r->path, "%s", path);
  }
  const char* second = strchr(player, '+');
  r->player = atoi(player); r->also = second ? atoi(second + 1) : 0; r->count = 0;
  while (char* word = strtok(nullptr, " ")) {
    char a, b; int from, to, way = 1;
    if (sscanf(word, "%c%d>%c%d:%d", &a, &from, &b, &to, &way) < 4 || r->count == 64 || from < 0) continue;
    if (a == 'a' && from >= ABS_CNT) continue;
    r->maps[r->count++] = Map{a == 'k' ? EV_KEY : EV_ABS, from, b == 'k' ? EV_KEY : EV_ABS, to, way};
    if (a == 'a') { input_absinfo i{}; if (!ioctl(r->fd, EVIOCGABS(from), &i)) r->axes[from] = Axis{i.minimum, i.maximum}; }
  }
}

static void list() {
  if (DIR* d = opendir("/dev/input")) {
    while (dirent* e = readdir(d)) {
      if (strncmp(e->d_name, "event", 5)) continue;
      char path[64]; snprintf(path, sizeof path, "/dev/input/%.40s", e->d_name);
      int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC); if (fd < 0) continue;
      unsigned char keys[KEY_MAX / 8 + 1] = {}; ioctl(fd, EVIOCGBIT(EV_KEY, sizeof keys), keys);
      say("node %s %d", path, bit(keys, BTN_SOUTH)); close(fd);
    }
    closedir(d);
  }
  if (FILE* f = popen("dumpsys input", "r")) {
    char line[400];
    while (fgets(line, sizeof line, f)) {
      char* at = line; while (*at == ' ') at++;
      at[strcspn(at, "\n")] = 0;
      if (!strncmp(at, "Path: ", 6) || !strncmp(at, "Descriptor: ", 12) || !strncmp(at, "KeyLayoutFile: ", 15)) say("info %s", at);
    }
    pclose(f);
  }
  say("end");
}

static void layout(const char* path) {
  const char* end = strrchr(path, '.');
  if (strstr(path, "/usr/keylayout/") && !strstr(path, "..") && end && !strcmp(end, ".kl")) if (FILE* f = fopen(path, "re")) {
    char line[200];
    while (fgets(line, sizeof line, f)) { line[strcspn(line, "\n")] = 0; if (!strncmp(line, "key", 3) || !strncmp(line, "axis", 4)) say("layout %s", line); }
    fclose(f);
  }
  say("end");
}

static void play(int players, bool spare) {
  if (players < 1) players = 1;
  if (players > MostPlayers) players = MostPlayers;
  // Some handhelds swap the first new controller for a copy of their own. This one is for them.
  if (spare && spareFd < 0 && !ownCount) { spareFd = make("Brekitt Player 0", SpareKind); usleep(1500000); }
  while (ownCount > players) unmake(owns[--ownCount].fd);
  while (ownCount < players) {
    char name[32]; snprintf(name, sizeof name, "Brekitt Player %d", ownCount + 1);
    int fd = make(name, Kinds[ownCount]);
    if (fd < 0) { say("error %s", strerror(errno)); return; }
    owns[ownCount++] = Own{fd};
    // Android lists them in the order it notices them.
    usleep(150000);
  }
  say("playing %d", ownCount);
}

/** What the game wants to be felt goes to the app, which can reach the real controller's motors. */
static void rumble(int at) {
  static ff_effect kept[MostPlayers][16]; input_event e;
  while (read(owns[at].fd, &e, sizeof e) == sizeof e) {
    if (e.type == EV_UINPUT && e.code == UI_FF_UPLOAD) {
      uinput_ff_upload u{}; u.request_id = e.value; ioctl(owns[at].fd, UI_BEGIN_FF_UPLOAD, &u);
      if (u.effect.id >= 0 && u.effect.id < 16) kept[at][u.effect.id] = u.effect;
      u.retval = 0; ioctl(owns[at].fd, UI_END_FF_UPLOAD, &u);
    } else if (e.type == EV_UINPUT && e.code == UI_FF_ERASE) {
      uinput_ff_erase u{}; u.request_id = e.value; ioctl(owns[at].fd, UI_BEGIN_FF_ERASE, &u); u.retval = 0; ioctl(owns[at].fd, UI_END_FF_ERASE, &u);
    } else if (e.type == EV_FF && e.code < 16) {
      const ff_effect& f = kept[at][e.code];
      if (e.value) say("rumble %d %d %d %d", at + 1, f.u.rumble.strong_magnitude, f.u.rumble.weak_magnitude, f.replay.length);
      else say("rumble %d 0 0 0", at + 1);
    }
  }
}

static void leave() { close(client); client = -1; }

static void command(char* line) {
  if (!strcmp(line, "list")) list();
  else if (!strncmp(line, "layout ", 7)) layout(line + 7);
  else if (!strncmp(line, "only ", 5)) {
    int n = atoi(line + 5); if (n < 1 || n > MostPlayers) n = 1;
    while (ownCount) unmake(owns[--ownCount].fd);
    char name[32]; snprintf(name, sizeof name, "Brekitt Player %d", n);
    int fd = make(name, Kinds[n - 1]);
    if (fd < 0) { say("error %s", strerror(errno)); return; }
    owns[ownCount++] = Own{fd}; say("playing 1");
  }
  else if (!strncmp(line, "play ", 5)) { int n = 1, spare = 0; sscanf(line + 5, "%d %d", &n, &spare); play(n, spare); }
  else if (!strncmp(line, "take ", 5)) take(line + 5);
  else if (!strncmp(line, "free ", 5)) { for (int i = 0; i < realCount; i++) if (!strcmp(reals[i].path, line + 5)) { drop(i); break; } }
  else if (!strncmp(line, "first ", 6)) { speakUntil = now() + atoi(line + 6); pressed = false; }
  // A game that runs already could react to it.
  else if (!strcmp(line, "speak")) { if (!pressed) speak(ownCount); }
  else if (!strcmp(line, "stop")) { stopAll(); say("stopped"); }
  else if (!strcmp(line, "quit")) { stopAll(); ending = 1; }
}

int main(int argc, char** argv) {
  // The word comes in the surroundings: everyone may read how a program was started.
  const char* given = getenv("BREKITT_WORD");
  if (!given || strlen(given) < 16) { puts("no word"); return 1; }
  static char word[128]; snprintf(word, sizeof word, "%s", given); unsetenv("BREKITT_WORD");
  for (int s : {SIGHUP, SIGPIPE}) signal(s, SIG_IGN);
  for (int s : {SIGINT, SIGTERM}) signal(s, [](int) { ending = 1; });
  server = socket(AF_INET, SOCK_STREAM | SOCK_NONBLOCK | SOCK_CLOEXEC, 0);
  sockaddr_in at{}; at.sin_family = AF_INET; at.sin_addr.s_addr = htonl(INADDR_LOOPBACK); socklen_t size = sizeof at;
  if (bind(server, (sockaddr*)&at, size) || listen(server, 2) || getsockname(server, (sockaddr*)&at, &size)) { printf("error %s\n", strerror(errno)); return 1; }
  int probe = open("/dev/uinput", O_RDWR | O_CLOEXEC); if (probe < 0) { printf("error uinput %s\n", strerror(errno)); return 1; } close(probe);
  pid_t child = fork(); if (child < 0) { puts("error fork"); return 1; }
  if (child) { printf("port %d\n", ntohs(at.sin_port)); return 0; }
  setsid(); int nothing = open("/dev/null", O_RDWR); for (int fd : {0, 1, 2}) dup2(nothing, fd);

  char have[8192]; size_t length = 0;
  while (!ending) {
    pollfd p[2 + MostDevices + MostPlayers]; int n = 0; bool waiting = false;
    p[n++] = {server, POLLIN, 0}; p[n++] = {client, POLLIN, 0};
    int realsThen = realCount, ownsThen = ownCount;
    for (int i = 0; i < realsThen; i++) { p[n++] = {reals[i].fd, POLLIN, 0}; if (!reals[i].hidden) waiting = true; }
    for (int i = 0; i < ownsThen; i++) p[n++] = {owns[i].fd, POLLIN, 0};
    if (poll(p, n, waiting ? 20 : -1) < 0) continue;
    for (int i = 0; i < ownsThen; i++) if (p[2 + realsThen + i].revents & POLLIN) rumble(i);
    for (int i = realsThen - 1; i >= 0; i--) {
      Real& r = reals[i];
      if (p[2 + i].revents & POLLIN) {
        input_event e[64]; ssize_t got = read(r.fd, e, sizeof e);
        if (got < 0 && errno == ENODEV) { say("gone %s", r.path); drop(i); continue; }
        // Until it is hidden, Android passes it on by itself.
        if (r.hidden) for (size_t k = 0; k < (got > 0 ? got / sizeof e[0] : 0); k++) pass(r, e[k]);
      } else if (p[2 + i].revents & (POLLERR | POLLHUP)) { say("gone %s", r.path); drop(i); continue; }
      if (!r.hidden) hide(r);
    }
    if (client >= 0 && p[1].revents) {
      ssize_t got = recv(client, have + length, sizeof have - 1 - length, MSG_DONTWAIT);
      if (got <= 0) { if (got == 0 || (errno != EAGAIN && errno != EINTR)) { leave(); length = 0; } }
      else {
        length += got; have[length] = 0;
        while (char* end = (char*)memchr(have, '\n', length)) {
          *end = 0; size_t used = end + 1 - have; command(have);
          length -= used; memmove(have, end + 1, length); if (client < 0) { length = 0; break; }
        }
        if (length == sizeof have - 1) { leave(); length = 0; }
      }
    }
    if (p[0].revents & POLLIN) {
      int next = accept4(server, nullptr, nullptr, SOCK_CLOEXEC);
      // The newest connection is the app; an older one is left from before it was closed. But a stranger must not push it out.
      if (next >= 0) {
        char said[128] = {}; size_t at = 0; long long until = now() + 300;
        while (at < sizeof said - 1 && now() < until) {
          pollfd one{next, POLLIN, 0};
          if (poll(&one, 1, (int)(until - now())) < 1 || recv(next, said + at, 1, 0) != 1 || said[at] == '\n') break;
          at++;
        }
        said[at] = 0;
        if (!strcmp(said, word)) { if (client >= 0) close(client); client = next; length = 0; say("ready %d %d", Version, ownCount); }
        else close(next);
      }
    }
  }
  stopAll(); return 0;
}
