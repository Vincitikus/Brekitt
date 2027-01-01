// Test only: virtual controllers through uinput, hiding real ones, and the delay of passing input on.
#include <linux/uinput.h>
#include <linux/input.h>
#include <sys/ioctl.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <initializer_list>
#include <unistd.h>

// small stand-ins so that the program stays small
template<class T> struct Vec { T* d = nullptr; size_t n = 0, c = 0; Vec() {} explicit Vec(size_t k) { for (size_t i = 0; i < k; i++) push_back(T()); }
  void push_back(T v) { if (n == c) { c = c ? c * 2 : 16; d = (T*)realloc(d, c * sizeof(T)); } d[n++] = v; } size_t size() const { return n; } bool empty() const { return !n; } T& operator[](size_t i) { return d[i]; } T* data() { return d; } T* begin() { return d; } T* end() { return d + n; } T& back() { return d[n - 1]; } };
struct Str { char s[4096]; Str(const char* t = "") { snprintf(s, sizeof s, "%s", t); } const char* c_str() const { return s; } bool empty() const { return !s[0]; } bool operator==(const char* o) const { return !strcmp(s, o); } };
static Str join(const char* a, const char* b) { Str r; snprintf(r.s, sizeof r.s, "%s%s", a, b); return r; }
static Str num(const char* a, int i) { Str r; snprintf(r.s, sizeof r.s, "%s%d", a, i); return r; }
static int cmp(const void* a, const void* b) { long long x = *(long long*)a, y = *(long long*)b; return x < y ? -1 : x > y; }
static volatile bool stop = false;
static void onSignal(int) { stop = true; }
static long long us() { timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1000000LL + t.tv_nsec / 1000; }
static bool bit(const unsigned char* b, int n) { return b[n / 8] >> (n % 8) & 1; }
static void emit(int fd, int type, int code, int value) { input_event e{}; e.type = type; e.code = code; e.value = value; if (write(fd, &e, sizeof e) != sizeof e) printf("write failed: %s\n", strerror(errno)); }
static Str nodeOf(int ui) {
  char sys[64] = {}; if (ioctl(ui, UI_GET_SYSNAME(sizeof sys), sys) < 0) return "";
  Str dir = join("/sys/devices/virtual/input/", sys), out;
  for (int i = 0; i < 100 && out.empty(); i++) { if (DIR* d = opendir(dir.c_str())) { while (dirent* e = readdir(d)) if (!strncmp(e->d_name, "event", 5)) out = join("/dev/input/", e->d_name); closedir(d); } if (out.empty()) usleep(10000); }
  return out;
}
// Android joins controllers with the same ID into one, so every player gets an Xbox ID of its own, all with the same layout.
static const int Ids[] = {0x02a1, 0x0291, 0x0719, 0x02d1, 0x02dd, 0x02e3, 0x02ea, 0x0b12};
static int create(const char* name, int product = 0x028e) {
  int fd = open("/dev/uinput", O_RDWR | O_NONBLOCK);
  if (fd < 0) { printf("cannot open /dev/uinput: %s\n", strerror(errno)); return -1; }
  for (int t : {EV_KEY, EV_ABS, EV_FF, EV_SYN}) ioctl(fd, UI_SET_EVBIT, t);
  for (int k : {BTN_A, BTN_B, BTN_X, BTN_Y, BTN_TL, BTN_TR, BTN_SELECT, BTN_START, BTN_MODE, BTN_THUMBL, BTN_THUMBR}) ioctl(fd, UI_SET_KEYBIT, k);
  ioctl(fd, UI_SET_FFBIT, FF_RUMBLE);
  for (int a : {ABS_X, ABS_Y, ABS_RX, ABS_RY, ABS_Z, ABS_RZ, ABS_HAT0X, ABS_HAT0Y}) {
    uinput_abs_setup s{}; s.code = a; bool hat = a >= ABS_HAT0X, trigger = a == ABS_Z || a == ABS_RZ;
    s.absinfo.minimum = hat ? -1 : trigger ? 0 : -32768; s.absinfo.maximum = hat ? 1 : trigger ? 255 : 32767;
    if (ioctl(fd, UI_ABS_SETUP, &s) < 0) printf("axis failed: %s\n", strerror(errno));
  }
  uinput_setup s{}; s.id.bustype = BUS_USB; s.id.vendor = 0x045e; s.id.product = product; s.id.version = 0x0114; s.ff_effects_max = 16;
  strncpy(s.name, name, sizeof s.name - 1);
  if (ioctl(fd, UI_DEV_SETUP, &s) < 0 || ioctl(fd, UI_DEV_CREATE) < 0) { printf("create failed: %s\n", strerror(errno)); close(fd); return -1; }
  return fd;
}
static void force(int fd, int player) {
  input_event e;
  while (read(fd, &e, sizeof e) == sizeof e) {
    if (e.type == EV_UINPUT && e.code == UI_FF_UPLOAD) { uinput_ff_upload u{}; u.request_id = e.value; ioctl(fd, UI_BEGIN_FF_UPLOAD, &u); printf("vibration for player %d: strong %d weak %d ms %d\n", player, u.effect.u.rumble.strong_magnitude, u.effect.u.rumble.weak_magnitude, u.effect.replay.length); u.retval = 0; ioctl(fd, UI_END_FF_UPLOAD, &u); }
    else if (e.type == EV_UINPUT && e.code == UI_FF_ERASE) { uinput_ff_erase u{}; u.request_id = e.value; ioctl(fd, UI_BEGIN_FF_ERASE, &u); u.retval = 0; ioctl(fd, UI_END_FF_ERASE, &u); }
    else if (e.type == EV_FF) printf("vibration play for player %d: effect %d value %d\n", player, e.code, e.value);
  }
}
static int list() {
  for (int i = 0; i < 64; i++) {
    Str p = num("/dev/input/event", i); if (access(p.c_str(), F_OK)) continue;
    int fd = open(p.c_str(), O_RDONLY | O_NONBLOCK); if (fd < 0) { printf("%s cannot open: %s\n", p.c_str(), strerror(errno)); continue; }
    char n[256] = {}, u[256] = {}; input_id id{}; unsigned char k[KEY_MAX / 8 + 1] = {};
    ioctl(fd, EVIOCGNAME(sizeof n), n); ioctl(fd, EVIOCGUNIQ(sizeof u), u); ioctl(fd, EVIOCGID, &id); ioctl(fd, EVIOCGBIT(EV_KEY, sizeof k), k);
    printf("%s bus %04x id %04x:%04x gamepad=%d unique=%s name=%s\n", p.c_str(), id.bustype, id.vendor, id.product, bit(k, BTN_A) || bit(k, BTN_TRIGGER), u[0] ? "yes" : "no", n); close(fd);
  }
  return 0;
}
static void report(const char* what, Vec<long long> v) {
  if (v.empty()) { printf("%s: nothing arrived\n", what); return; }
  qsort(v.data(), v.size(), sizeof(long long), cmp); long long sum = 0; for (auto x : v) sum += x;
  printf("%s: n=%zu average %lld us, median %lld, 99%% %lld, most %lld\n", what, v.size(), sum / (long long)v.size(), v[v.size() / 2], v[v.size() * 99 / 100], v.back());
}
// pads at once, each sending about rate events a second, for n rounds
static int delay(int pads, int n, int rate) {
  Vec<int> src(pads), in(pads), out(pads), seen(pads);
  for (int i = 0; i < pads; i++) {
    src[i] = create(num("Brekitt Test Source ", i + 1).c_str()); out[i] = create(num("Brekitt Player ", i + 1).c_str(), Ids[i % 8]); if (src[i] < 0 || out[i] < 0) return 1;
    Str a = nodeOf(src[i]), b = nodeOf(out[i]); sleep(1);
    in[i] = open(a.c_str(), O_RDONLY | O_NONBLOCK); seen[i] = open(b.c_str(), O_RDONLY | O_NONBLOCK);
    if (in[i] < 0 || seen[i] < 0) { printf("cannot open %s %s: %s\n", a.c_str(), b.c_str(), strerror(errno)); return 1; }
    if (ioctl(in[i], EVIOCGRAB, 1) < 0) { printf("hiding failed: %s\n", strerror(errno)); return 1; }
  }
  // the relay runs as its own process, as it would in the app
  pid_t relay = fork();
  if (!relay) { Vec<pollfd> p; for (int f : in) p.push_back({f, POLLIN, 0}); for (;;) { poll(p.data(), p.size(), -1); input_event e[64]; for (int i = 0; i < pads; i++) if (p[i].revents & POLLIN) { int r = read(in[i], e, sizeof e); if (r > 0) (void)!write(out[i], e, r); } } }
  Vec<long long> got; int lost = 0;
  for (int r = 0; r < n && !stop; r++) for (int i = 0; i < pads; i++) {
    input_event e; while (read(seen[i], &e, sizeof e) > 0) {}
    long long t = us(); emit(src[i], EV_ABS, ABS_X, (r % 2 ? 1 : -1) * (1000 + r % 30000)); emit(src[i], EV_SYN, SYN_REPORT, 0);
    pollfd p{seen[i], POLLIN, 0}; if (poll(&p, 1, 200) > 0) got.push_back(us() - t); else lost++;
    usleep(1000000 / rate / pads);
  }
  kill(relay, SIGKILL); report("passing on", got); printf("lost %d\n", lost);
  for (int i = 0; i < pads; i++) { ioctl(out[i], UI_DEV_DESTROY); ioctl(src[i], UI_DEV_DESTROY); }
  return 0;
}
// run <pads> [event nodes to hide]: commands from stdin: press <player> <a|b|x|y|start|select|l1|r1|up|down|left|right> [ms], stick <player> <x> <y>, wait <ms>, quit
static int run(int pads, int argc, char** argv) {
  Vec<int> hidden, out;
  // SPARE=1: one more controller first, for devices that take over the first new one
  int spare = getenv("SPARE") ? create("Brekitt Spare") : -1; if (spare >= 0) sleep(2);
  for (int i = 0; i < argc; i++) { int f = open(argv[i], O_RDONLY | O_NONBLOCK); if (f < 0 || ioctl(f, EVIOCGRAB, 1) < 0) { printf("hiding %s failed: %s\n", argv[i], strerror(errno)); return 1; } hidden.push_back(f); printf("hidden: %s\n", argv[i]); }
  for (int i = 0; i < pads; i++) { int f = create(num("Brekitt Player ", i + 1).c_str(), Ids[i % 8]); if (f < 0) return 1; out.push_back(f); printf("player %d is %s\n", i + 1, nodeOf(f).c_str()); usleep(300000); }
  int passed = 0; char buf[8192]; size_t have = 0; printf("ready\n"); fflush(stdout);
  auto service = [&](int ms) { long long end = us() + ms * 1000LL; do { Vec<pollfd> p; for (int f : hidden) p.push_back({f, POLLIN, 0}); for (int f : out) p.push_back({f, POLLIN, 0}); long long wait = (end - us()) / 1000; int left = wait > 0 ? wait : 0; if (poll(p.data(), p.size(), left) > 0) { for (size_t i = 0; i < hidden.size(); i++) if (p[i].revents & POLLIN) { input_event e[64]; int r = read(hidden[i], e, sizeof e); if (r > 0 && !out.empty()) { (void)!write(out[0], e, r); passed += r / sizeof e[0]; } } for (size_t i = 0; i < out.size(); i++) force(out[i], i + 1); } fflush(stdout); } while (us() < end && !stop); };
  fcntl(0, F_SETFL, fcntl(0, F_GETFL) | O_NONBLOCK);
  while (!stop) {
    char c[256]; int r = read(0, c, sizeof c); if (r > 0 && have + r < sizeof buf) { memcpy(buf + have, c, r); have += r; } else if (r == 0) { usleep(20000); }
    char* nl; while ((nl = (char*)memchr(buf, '\n', have))) {
      *nl = 0; Str line = buf; size_t used = nl + 1 - buf; have -= used; memmove(buf, buf + used, have); char what[32] = {}, key[32] = {}; int a = 0, b = 0, d = 0;
      if (line == "quit") { stop = true; break; }
      if (sscanf(line.c_str(), "wait %d", &a) == 1) { service(a); continue; }
      if (sscanf(line.c_str(), "stick %d %d %d", &a, &b, &d) == 3 && a >= 1 && a <= pads) { emit(out[a - 1], EV_ABS, ABS_X, b); emit(out[a - 1], EV_ABS, ABS_Y, d); emit(out[a - 1], EV_SYN, SYN_REPORT, 0); printf("stick %d %d %d\n", a, b, d); continue; }
      int ms = 120; if (sscanf(line.c_str(), "%31s %d %31s %d", what, &a, key, &ms) >= 3 && !strcmp(what, "press") && a >= 1 && a <= pads) {
        Str k = key; int code = k == "a" ? BTN_A : k == "b" ? BTN_B : k == "x" ? BTN_X : k == "y" ? BTN_Y : k == "start" ? BTN_START : k == "select" ? BTN_SELECT : k == "l1" ? BTN_TL : k == "r1" ? BTN_TR : 0; int f = out[a - 1];
        if (code) { emit(f, EV_KEY, code, 1); emit(f, EV_SYN, SYN_REPORT, 0); service(ms); emit(f, EV_KEY, code, 0); emit(f, EV_SYN, SYN_REPORT, 0); }
        else { int ax = k == "left" || k == "right" ? ABS_HAT0X : ABS_HAT0Y, v = k == "left" || k == "up" ? -1 : 1; emit(f, EV_ABS, ax, v); emit(f, EV_SYN, SYN_REPORT, 0); service(ms); emit(f, EV_ABS, ax, 0); emit(f, EV_SYN, SYN_REPORT, 0); }
        printf("pressed %d %s\n", a, key); continue; }
      printf("unknown: %s\n", line.c_str());
    }
    service(15);
  }
  printf("passed on %d events from the hidden controls\n", passed);
  for (int f : out) ioctl(f, UI_DEV_DESTROY); for (int f : hidden) ioctl(f, EVIOCGRAB, 0); if (spare >= 0) ioctl(spare, UI_DEV_DESTROY); printf("everything is back\n"); return 0;
}
int main(int argc, char** argv) {
  signal(SIGINT, onSignal); signal(SIGTERM, onSignal); signal(SIGHUP, onSignal); signal(SIGPIPE, SIG_IGN);
  Str m = argc > 1 ? argv[1] : ""; if (m == "list") return list();
  if (m == "delay") return delay(argc > 2 ? atoi(argv[2]) : 1, argc > 3 ? atoi(argv[3]) : 1000, argc > 4 ? atoi(argv[4]) : 250);
  if (m == "run" && argc > 2) return run(atoi(argv[2]), argc - 3, argv + 3);
  puts("list | delay [pads] [rounds] [rate] | run <pads> [event nodes to hide]"); return 1;
}
