# Concurrent Classroom Simulation (Java)

Coursework for *Parallel and Distributed Programming for Big Data*, MSc in Big Data
Management and Analytics, Griffith College Dublin (November 2026).

A multi-threaded simulation of a college with four classrooms (W201, W202, W101, JS101).
Student, visitor and lecturer threads move between rooms, and a monitor thread prints the
state of every room every two seconds.

## Rules enforced
- A room never holds more students than its capacity, or more than five visitors.
- Only one lecturer can be in a room at a time.
- Once a lecturer enters, no one may enter and students may not leave.
- A lecture starts only after every student inside has checked in.

## Design
- One `ReentrantLock` per room, so different rooms never block each other.
- Each rule is a `Condition`, and every wait is inside a `while` loop that re-checks the rule.
- A binary `Semaphore` per room admits one lecturer. The lecturer acquires the semaphore
  **before** the lock; waiting for it while holding the lock could deadlock.
- Lecturers follow a fixed timetable and rotate between rooms.

## Run
```
javac Assignment1.java
java Assignment1
```
The program runs for 30 seconds. I also tested it with 400 student threads, and the rules still held.
