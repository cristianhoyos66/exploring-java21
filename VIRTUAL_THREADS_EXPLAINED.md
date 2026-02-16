# Virtual Threads: A Complete Guide

## Table of Contents
1. [Thread Hierarchy](#thread-hierarchy)
2. [Hardware Controllers](#hardware-controllers)
3. [How I/O Actually Works](#how-io-actually-works)
4. [Platform Threads vs Virtual Threads](#platform-threads-vs-virtual-threads)
5. [Real-World Examples](#real-world-examples)
6. [Performance Comparison](#performance-comparison)

---

## Thread Hierarchy

### The Three Layers

```
┌─────────────────────────────────────────────────────────┐
│  Layer 3: Application Threads (Java)                    │
│  ┌──────────────────────────────────────────────────┐   │
│  │ Virtual Threads (millions possible)              │   │
│  │ - Lightweight (~KB each)                         │   │
│  │ - Managed by JVM                                 │   │
│  │ - Mount/unmount on carrier threads (OS threads)  │   │
│  └──────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────┘
                         │
                         ▼
┌─────────────────────────────────────────────────────────┐
│  Layer 2: OS Threads (hundreds/thousands possible)      │
│  Note: Also called "Platform Threads" in Java           │
│  - Stored in RAM when not running                       │
│  - Thread Control Block (TCB) + Stack (~1-8 MB each)    │
│  - Time-sliced by OS scheduler                          │
│  - Traditional Java threads (new Thread()) map 1:1 here │
└─────────────────────────────────────────────────────────┘
                         │
                         ▼
┌─────────────────────────────────────────────────────────┐
│  Layer 1: Hardware Threads (4 on your system)           │
│  - Physical CPU cores (2 cores × 2 hyperthreads = 4)    │
│  - Only 4 things can execute simultaneously             │
│  - The actual execution units                           │
└─────────────────────────────────────────────────────────┘
```

### How OS Threads Work (Time-Slicing)

```
You have 4 Hardware Threads but 400 OS Threads

RAM contains all 400 Thread Control Blocks:
┌────────────────────────────────────────────────────┐
│ TCB #1:  [saved registers, stack ptr, state]      │
│ TCB #2:  [saved registers, stack ptr, state]      │
│ TCB #3:  [saved registers, stack ptr, state]      │
│ ...                                                 │
│ TCB #400: [saved registers, stack ptr, state]     │
└────────────────────────────────────────────────────┘

Time: 0-10ms - These 4 are loaded into CPU:
┌────────────┬────────────┬────────────┬────────────┐
│ HW Thread 1│ HW Thread 2│ HW Thread 3│ HW Thread 4│
│ Running    │ Running    │ Running    │ Running    │
│ OS Thr #5  │ OS Thr #12 │ OS Thr #23 │ OS Thr #7  │
└────────────┴────────────┴────────────┴────────────┘

[CONTEXT SWITCH - Save CPU state to TCBs, load new TCBs]

Time: 10-20ms - Different 4 loaded:
┌────────────┬────────────┬────────────┬────────────┐
│ HW Thread 1│ HW Thread 2│ HW Thread 3│ HW Thread 4│
│ Running    │ Running    │ Running    │ Running    │
│ OS Thr #89 │ OS Thr #3  │ OS Thr #156│ OS Thr #42 │
└────────────┴────────────┴────────────┴────────────┘
```

---

## Hardware Controllers

These devices handle I/O operations **independently** of CPU/threads:

### 1. Network Interface Card (NIC)
```
Purpose: Network I/O
Examples:
- HTTP requests
- Database queries (remote)
- API calls
- WebSocket connections

┌──────────────┐
│ Your Thread  │ "Read from socket"
└──────┬───────┘
       │ syscall
       ▼
┌──────────────────────┐
│   OS Kernel          │ Register interest, return immediately
└──────┬───────────────┘
       │
       ▼
┌─────────────────────────────────────┐
│  Network Card (independent!)        │
│  - Waits for packets                │
│  - Uses DMA to write to RAM         │
│  - Triggers interrupt when ready    │
└─────────────────────────────────────┘
```

### 2. Disk Controller
```
Purpose: File/Storage I/O
Examples:
- Reading files
- Writing logs
- Database queries (local DB)
- Loading images

┌──────────────┐
│ Your Thread  │ "Read file block 12345"
└──────┬───────┘
       │ syscall
       ▼
┌──────────────────────┐
│   OS Kernel          │ Register request, return immediately
└──────┬───────────────┘
       │
       ▼
┌─────────────────────────────────────┐
│  Disk Controller (independent!)     │
│  - Moves disk head (HDD)            │
│  - Reads NAND flash (SSD)           │
│  - Uses DMA to transfer to RAM      │
│  - Triggers interrupt when done     │
└─────────────────────────────────────┘
```

### 3. USB Controller
```
Purpose: USB device I/O
Examples: Keyboard, mouse, external drives, cameras

Device: Manages USB bus, DMA transfers, interrupts
```

### 4. GPU
```
Purpose: Graphics & compute
Examples: Rendering, CUDA, ML operations

Device: Thousands of cores, independent processing, signals via interrupt
```

### 5. DMA Controller
```
Purpose: Memory transfers without CPU
Used by: Network card, disk controller, audio, etc.

Copies data directly between devices and RAM
```

### 6. Audio Controller
```
Purpose: Sound input/output
Examples: Playing audio, recording

Device: Processes audio streams independently
```

### 7. Timer/RTC
```
Purpose: Time-based events
Examples: Thread.sleep(), timeouts, scheduling

Device: Hardware timer generates periodic interrupts
```

---

## How I/O Actually Works

### The Complete Flow: Network Read Example

```
Step 1: Thread initiates I/O
┌─────────────────┐
│ Java Code       │  socket.read(buffer);
│ (Your Thread)   │
└────────┬────────┘
         │
         ▼
┌─────────────────┐
│ JVM             │  Intercepts call
└────────┬────────┘
         │
         ▼
┌─────────────────┐
│ OS Kernel       │  epoll_ctl(socket, ADD, ...)
│ (syscall)       │  [Returns immediately - non-blocking!]
└────────┬────────┘
         │
         │ "Tell me when socket has data"
         │
         ▼
    [Returns to thread - thread can now unmount]


Step 2: I/O happens independently (NO THREAD INVOLVED)
┌──────────────────────────────────────────┐
│  Internet → Router → Network Card        │
│                                          │
│  Network Card:                           │
│  1. Receives packet (hardware)           │
│  2. DMA: Copies to RAM buffer           │
│  3. Triggers HARDWARE INTERRUPT          │
└──────────────────┬───────────────────────┘
                   │
                   ▼
         [CPU Interrupt Handler]
         (Kernel runs for ~1μs)
                   │
                   ▼
         Marks socket as "readable"
         Adds to epoll ready list


Step 3: Thread discovers I/O completed
┌─────────────────┐
│ JVM Poller      │  epoll_wait() - "Which sockets are ready?"
│ (carrier thread)│
└────────┬────────┘
         │
         ▼
┌─────────────────┐
│ OS Kernel       │  Returns: "Socket X has data"
└────────┬────────┘
         │
         ▼
┌─────────────────┐
│ JVM Scheduler   │  Remount virtual thread!
└─────────────────┘
```

### Key Insight: DMA (Direct Memory Access)

```
WITHOUT DMA (old way - CPU does the copying):
┌──────────┐     ┌─────────┐     ┌──────────┐
│ Network  │ →→→ │   CPU   │ →→→ │   RAM    │
│  Card    │     │ (busy!) │     │          │
└──────────┘     └─────────┘     └──────────┘
CPU is busy copying data, can't do other work


WITH DMA (modern way - device copies directly):
┌──────────┐                     ┌──────────┐
│ Network  │  ═════════════════→ │   RAM    │
│  Card    │     (DMA transfer)  │          │
└──────────┘                     └──────────┘
         │
         └─→ Interrupt when done

CPU is FREE to do other work during transfer!
```

---

## Platform Threads vs Virtual Threads

### Scenario: 1000 concurrent HTTP requests, each takes 100ms

#### Platform Threads (Pool of 4)

```java
ExecutorService executor = Executors.newFixedThreadPool(4);
for (int i = 0; i < 1000; i++) {
    executor.submit(() -> {
        httpClient.get(url);  // 100ms I/O
        process();            // 10ms CPU
    });
}
```

**What happens:**

```
Time: 0ms
┌──────────────────────────────────────────────────┐
│ Thread 1: httpClient.get() → BLOCKED            │
│ Thread 2: httpClient.get() → BLOCKED            │
│ Thread 3: httpClient.get() → BLOCKED            │
│ Thread 4: httpClient.get() → BLOCKED            │
└──────────────────────────────────────────────────┘
Requests 5-1000: Waiting in queue

Time: 100ms (first 4 complete)
Thread 1-4: process() then take requests 5-8

Total Time: 1000 / 4 * 100ms = 25 seconds
Thread Utilization: LOW (threads blocked 90% of time)
Memory: 4 threads × 2MB = 8 MB
```

**Timeline:**
```
Thread 1: [===BLOCKED===][C] [===BLOCKED===][C] [===BLOCKED===][C] ...
Thread 2: [===BLOCKED===][C] [===BLOCKED===][C] [===BLOCKED===][C] ...
Thread 3: [===BLOCKED===][C] [===BLOCKED===][C] [===BLOCKED===][C] ...
Thread 4: [===BLOCKED===][C] [===BLOCKED===][C] [===BLOCKED===][C] ...

Legend: [===BLOCKED===] = Thread blocked on I/O (wasted)
        [C] = CPU processing (useful work)
```

#### Virtual Threads (4 Carrier Threads)

```java
for (int i = 0; i < 1000; i++) {
    Thread.startVirtualThread(() -> {
        httpClient.get(url);  // 100ms I/O
        process();            // 10ms CPU
    });
}
```

**What happens:**

```
Time: 0ms - All 1000 virtual threads start
VT 1-1000: Call httpClient.get()
           JVM: epoll_ctl() for all 1000 sockets
           All VTs unmount

Carrier Threads: FREE (or scheduling other runnable VTs)

┌──────────────────────────────────────────────────────┐
│ Carrier 1: [Scheduling VTs / Running other work]    │
│ Carrier 2: [Scheduling VTs / Running other work]    │
│ Carrier 3: [Polling epoll_wait]                     │
│ Carrier 4: [Scheduling VTs / Running other work]    │
└──────────────────────────────────────────────────────┘

Network Cards: Handling 1000 concurrent requests


Time: ~100ms - HTTP responses start arriving
Interrupts fire → epoll_wait returns ready sockets
VTs remount on carrier threads as they become ready
Carrier threads process results

Total Time: ~100ms (I/O latency) + ~2.5s (CPU work) = ~2.6s
Thread Utilization: HIGH (carriers always working)
Memory: 4 carriers × 2MB + 1000 VTs × 10KB = 18 MB
```

**Timeline:**
```
Carrier 1: [VT1][VT5][VT12][VT8][VT45][VT23]... (keeps switching)
Carrier 2: [VT2][VT7][VT18][VT9][VT67][VT34]...
Carrier 3: [VT3][VT4][VT13][VT22][VT89][VT11]...
Carrier 4: [VT4][VT6][VT19][VT44][VT77][VT91]...

All carriers stay BUSY, no blocking!
VTs unmount during I/O, remount when ready
```

---

## Real-World Examples

### Example 1: Web Server Handling Requests

```java
// Traditional: ThreadPoolExecutor with 200 platform threads
ExecutorService executor = Executors.newFixedThreadPool(200);

server.handle(request -> {
    executor.submit(() -> {
        User user = database.findUser(id);        // 50ms I/O
        Orders orders = database.getOrders(id);   // 50ms I/O
        String html = template.render(user, orders); // 10ms CPU
        return html;
    });
});

// Memory: 200 threads × 2MB = 400 MB
// Concurrent requests: 200 max
// If 10,000 concurrent users → many queued
```

```java
// Virtual Threads: Simple and scalable
server.handle(request -> {
    Thread.startVirtualThread(() -> {
        User user = database.findUser(id);        // 50ms I/O (unmounts)
        Orders orders = database.getOrders(id);   // 50ms I/O (unmounts)
        String html = template.render(user, orders); // 10ms CPU
        return html;
    });
});

// Memory: ~4-8 carrier threads + virtual threads overhead
// Concurrent requests: 10,000+ easily
// All carrier threads stay busy serving requests
```

### Example 2: Microservice Calling Multiple APIs

```java
// Fetch data from 5 different services
CompletableFuture<User> user = callUserService();
CompletableFuture<Orders> orders = callOrderService();
CompletableFuture<Payment> payment = callPaymentService();
CompletableFuture<Shipping> shipping = callShippingService();
CompletableFuture<Reviews> reviews = callReviewService();

// Platform threads: Need 5 threads blocked on I/O
// Virtual threads: 5 VTs unmount, 1-2 carrier threads handle all
```

### Example 3: Batch Processing

```java
// Process 100,000 files
for (File file : files) {
    Thread.startVirtualThread(() -> {
        byte[] data = Files.readAllBytes(file);    // Disk I/O - unmounts
        ProcessedData result = process(data);      // CPU work
        database.save(result);                     // Network I/O - unmounts
    });
}

// Platform threads: Would need huge pool or serialize
// Virtual threads: All 100,000 can be in-flight
// Disk controller & network card handle concurrent I/O
// Carrier threads stay busy with CPU work
```

---

## Performance Comparison

### Context Switch Cost

```
┌────────────────────────────────────────────────────┐
│ Operation                    │ Time                │
├────────────────────────────────────────────────────┤
│ OS Thread Context Switch     │ 1-10 microseconds   │
│ Virtual Thread Switch        │ 100-500 nanoseconds │
│                              │ 10-100× faster!     │
└────────────────────────────────────────────────────┘

Why OS context switch is expensive:
1. Enter kernel mode (privilege switch)
2. Save all CPU registers (~20-30 registers)
3. Update page tables (memory mapping)
4. Run scheduler algorithm (check all ready threads)
5. Load new thread's registers
6. Restore page tables
7. Exit kernel mode

Why virtual thread switch is cheap:
1. Save stack pointer (in Java heap)
2. Load different stack pointer
3. Continue (all in JVM, no kernel involved)
```

### Memory Overhead

```
┌────────────────────────────────────────────────────────┐
│ Thread Type        │ Per Thread │ 10,000 Threads       │
├────────────────────────────────────────────────────────┤
│ OS Thread          │ 1-8 MB     │ 10-80 GB             │
│ Virtual Thread     │ ~10 KB     │ ~100 MB              │
└────────────────────────────────────────────────────────┘
```

### Scalability

```
┌─────────────────────────────────────────────────────────┐
│ Threads  │ Platform Threads    │ Virtual Threads        │
├─────────────────────────────────────────────────────────┤
│ 100      │ ✓ Fine              │ ✓ Fine                 │
│ 1,000    │ ✓ OK                │ ✓ Fine                 │
│ 10,000   │ ⚠ Heavy             │ ✓ Fine                 │
│ 100,000  │ ✗ Not feasible      │ ✓ Fine                 │
│ 1,000,000│ ✗ Impossible        │ ✓ Possible             │
└─────────────────────────────────────────────────────────┘
```

### When to Use Each

```
┌──────────────────────────────────────────────────────────┐
│ Use Platform Threads:                                    │
│ - CPU-bound workloads (no I/O)                          │
│ - Small number of threads (< 100)                       │
│ - Need thread-local storage per OS thread               │
│ - Legacy code with ThreadLocal assumptions              │
└──────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────┐
│ Use Virtual Threads:                                     │
│ - I/O-bound workloads (network, disk, database)         │
│ - High concurrency (1000s+ concurrent operations)       │
│ - Web servers, microservices, API gateways              │
│ - Batch processing with I/O                             │
│ - Simplified async code (blocking style, async benefit) │
└──────────────────────────────────────────────────────────┘
```

---

## Summary

### The Key Innovation

Virtual threads separate **concurrency** (how many tasks) from **parallelism** (how many CPUs):

```
Concurrency = Number of tasks in progress
Parallelism = Number of tasks executing simultaneously

Platform Threads: Concurrency = Parallelism (limited by thread count)
Virtual Threads: Concurrency >> Parallelism (millions of tasks, few carriers)
```

### Why Virtual Threads Win for I/O

```
The Secret: I/O doesn't need threads!

Hardware controllers (network card, disk controller, etc.) handle I/O.
They notify the CPU via interrupts when complete.
No thread needs to sit and wait.

Platform Threads: Thread blocks → wasted resources
Virtual Threads: VT unmounts → carrier thread does other work → remounts when ready
```

### The Bottom Line

**On a system with 4 hardware threads:**
- You can have 400 OS threads (time-sliced by OS)
- You can have 4 carrier threads + millions of virtual threads
- Virtual threads let those 4 carrier threads stay productive
- I/O operations are handled by hardware independently
- Your threads just initiate and handle results

**Virtual threads are the best of both worlds:**
- Write blocking code (simple, easy to understand)
- Get async performance (high concurrency, efficient resource use)
- Scale to millions of concurrent operations

---

## Further Reading

- JEP 444: Virtual Threads (https://openjdk.org/jeps/444)
- Understanding I/O: epoll, kqueue, IOCP
- Direct Memory Access (DMA)
- CPU Interrupts and Interrupt Handlers
