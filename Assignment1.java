/*
 * Assignment1.java
 * Threads, Locks and Semaphores
 *
 * Student Name: Mingyu Yang
 * Student Number: 3184344
 *
 * 1. Threads
 * Student, Visitor, Lecturer and Monitor are threads (Lecture 1 Introduction)
 * They only call methods of Classroom, all the rules are inside Classroom  
 * All threads are daemon threads, so the program stops when main ends
 *
 * 2. Locks
 * Each classroom has its own ReentrantLock
 * Every shared field of a room is only used while holding this lock
 * I learned the lock, try and finally pattern from the Sharing Resources lecture
 * One lock per room means different rooms never block each other
 *
 * 3. Conditions
 * Each rule is a Condition and every wait is inside a while loop (Condition Variables lecture)
 * A thread that wakes up checks the rule again before it goes on
 * studentCanEnter - no lecturer and the room is not full
 * visitorCanEnter - no lecturer and fewer than 5 visitors
 * studentCanLeave - no lecturer in the room
 * allCheckedIn - every student inside has signed in
 * lecturerCanEnter - students kept in by the last lecture have left
 * The last one gives waiting students priority, like waiting writers in the Readers/Writers example
 *
 * 4. Semaphore
 * Each room has a binary semaphore so only one lecturer can be inside (Semaphores lecture)
 * The lecturer takes the semaphore before the lock, waiting for it while holding the lock could deadlock
 *
 * 5. Check-in
 * A student enters and then signs in
 * Signing in takes a short time, so it is done outside the lock
 *
 * 6. Timetable
 * A class starts every 10 seconds and lasts 6 seconds, the other 4 seconds are a break
 * In each slot every lecturer moves to the next room, so 2 of the 6 are free
 * At class time the lecturer closes the door and only waits for the students inside to sign in
 *
 * 7. Monitor
 * The monitor prints every room every 2 seconds, like the Garden example in the Sharing Resources lecture
 * It reads each room under its lock so every row is consistent
 * Counts are also shown between lectures, unlike the sample output, so students coming in and out can be seen
 * At the end main interrupts the monitor and joins it, like Lab1b, so no table is printed after "Simulation finished"
 *
 * 8. Assumptions
 * Capacity counts students only, the sample output shows W202 with 60 students and 2 visitors
 * At most 5 visitors per room
 * "Once all students check in" means the students who are inside when the door closes
 * Visitors may leave during a lecture, students may not
 * A lecture can start with no students
 * Column 3 of the table shows if a lecture is running
 * The program stops after SIM_TIME
 *
 * 9. Limitations
 * The lock is not fair, so a student may wait a long time at a busy room, but there is no deadlock
 * InterruptedException is ignored, the while loop checks the rule again
 *
 * 10. Sources
 * Lecture slides: Introduction, Sharing Resources, Condition Variables, Semaphores
 * A. B. Downey, The Little Book of Semaphores, the Faneuil Hall problem
 * https://greenteapress.com/wp/semaphores/
 * Only the idea is used, the code is my own
 * Java API docs for ReentrantLock, Condition and Semaphore
 *
 * 11. Testing
 * I ran the program and checked the table every 2 seconds
 * Students never go over the capacity of a room and visitors never go over 5
 * While a lecture is running (true) the number of students stays the same and visitors never go up
 * Each room has only one lecturer at a time and the lecturers move to a new room every class
 * I also ran it with STUDENTS = 400 and the rules still held
 */

import java.util.concurrent.*;
import java.util.concurrent.locks.*;

public class Assignment1 {
    static final int SIM_TIME = 30000; // run for 30 seconds
    static final int STUDENTS = 200;
    static final int VISITORS = 10;
    static final int FIRST_CLASS = 3000;   // first class after 3 seconds
    static final int CLASS_PERIOD = 10000; // a new class every 10 seconds
    static final int LECTURE_TIME = 6000;  // 6 seconds lecture, 4 seconds break
    static long startTime;

    public static void main(String[] args) throws InterruptedException {
        Classroom rooms[] = { new Classroom("W201", 60), new Classroom("W202", 60),
                              new Classroom("W101", 20), new Classroom("JS101", 30) };
        String names[] = { "Osama", "Barry", "Ahmed", "Abubakr", "Aqeel", "Waseem" };

        startTime = System.currentTimeMillis();
        Monitor monitor = new Monitor(rooms);
        startDaemon(monitor);
        for (int j = 0; j < names.length; j++)
            startDaemon(new Lecturer(j, names, rooms));
        for (int j = 0; j < STUDENTS; j++) startDaemon(new Student(rooms));
        for (int j = 0; j < VISITORS; j++) startDaemon(new Visitor(rooms));

        Thread.sleep(SIM_TIME);
        monitor.interrupt(); // stop the monitor
        monitor.join();      // wait until its last table is printed
        System.out.println("Simulation finished");
    }

    static void startDaemon(Thread t) {
        t.setDaemon(true); // daemon threads stop when main ends
        t.start();
    }

    static void pause(int min, int max) {
        try { Thread.sleep(min + (int) (Math.random() * (max - min))); }
        catch (InterruptedException e) {}
    }

    // sleep until t ms after the start
    static void waitUntil(long t) {
        long d = startTime + t - System.currentTimeMillis();
        if (d > 0) pause((int) d, (int) d + 1);
    }

    static Classroom randomRoom(Classroom rooms[]) {
        return rooms[(int) (Math.random() * rooms.length)];
    }
}

class Classroom {
    static final int MAX_VISITORS = 5;

    private final String name;
    private final int capacity;
    private String lecturer = null;      // null means no lecturer
    private boolean lectureRunning = false;
    private int students = 0;            // students inside
    private int checkedIn = 0;           // students inside who have signed in
    private int visitors = 0;
    private int waitingToLeave = 0;      // students waiting to leave

    private final Semaphore lecturerSem = new Semaphore(1); // binary semaphore
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition studentCanEnter = lock.newCondition();
    private final Condition visitorCanEnter = lock.newCondition();
    private final Condition studentCanLeave = lock.newCondition();
    private final Condition allCheckedIn = lock.newCondition();
    private final Condition lecturerCanEnter = lock.newCondition();

    public Classroom(String n, int c) { name = n; capacity = c; }

    // students
    public void studentEnter() {
        lock.lock();
        try {
            while (lecturer != null || students == capacity)
                try { studentCanEnter.await(); } catch (InterruptedException e) {}
            students++;
        } finally { lock.unlock(); }

        Assignment1.pause(100, 300); // sign in outside the lock

        lock.lock();
        try {
            checkedIn++;
            if (checkedIn == students) allCheckedIn.signal();
        } finally { lock.unlock(); }
    }

    public void studentLeave() {
        lock.lock();
        try {
            waitingToLeave++;
            while (lecturer != null)
                try { studentCanLeave.await(); } catch (InterruptedException e) {}
            waitingToLeave--;
            students--;
            checkedIn--;
            if (waitingToLeave == 0) lecturerCanEnter.signal();
            studentCanEnter.signal(); // one seat is free now
        } finally { lock.unlock(); }
    }

    // lecturer
    public void lecturerEnter(String lecturerName) {
        lecturerSem.acquireUninterruptibly(); // take the semaphore before the lock
        lock.lock();
        try {
            while (waitingToLeave > 0)
                try { lecturerCanEnter.await(); } catch (InterruptedException e) {}
            lecturer = lecturerName; // door closed, no one enters and students cannot leave
        } finally { lock.unlock(); }
    }

    public void startLecture() {
        lock.lock();
        try {
            while (checkedIn < students)
                try { allCheckedIn.await(); } catch (InterruptedException e) {}
            lectureRunning = true;
        } finally { lock.unlock(); }
    }

    public void lecturerLeave() {
        lock.lock();
        try {
            lecturer = null;
            lectureRunning = false;
            studentCanLeave.signalAll(); // wake everyone who was waiting
            studentCanEnter.signalAll();
            visitorCanEnter.signalAll();
        } finally { lock.unlock(); }
        lecturerSem.release();
    }

    // visitors
    public void visitorEnter() {
        lock.lock();
        try {
            while (lecturer != null || visitors == MAX_VISITORS)
                try { visitorCanEnter.await(); } catch (InterruptedException e) {}
            visitors++;
        } finally { lock.unlock(); }
    }

    public void visitorLeave() {
        lock.lock();
        try {
            visitors--;
            visitorCanEnter.signal();
        } finally { lock.unlock(); }
    }

    // monitor
    public String getStatus() {
        lock.lock();
        try {
            return String.format("%-8s %-10s %-8b %8d %8d", name,
                    lecturer == null ? "" : lecturer, lectureRunning, students, visitors);
        } finally { lock.unlock(); }
    }
}

class Student extends Thread {
    private Classroom rooms[];
    public Student(Classroom r[]) { rooms = r; }

    public void run() {
        while (true) {
            Classroom room = Assignment1.randomRoom(rooms);
            room.studentEnter();
            Assignment1.pause(3000, 8000); // stay in class
            room.studentLeave();
            Assignment1.pause(1000, 3000); // walk to another room
        }
    }
}

class Visitor extends Thread {
    private Classroom rooms[];
    public Visitor(Classroom r[]) { rooms = r; }

    public void run() {
        while (true) {
            Classroom room = Assignment1.randomRoom(rooms);
            room.visitorEnter();
            Assignment1.pause(1000, 4000);
            room.visitorLeave();
            Assignment1.pause(1000, 3000);
        }
    }
}

class Lecturer extends Thread {
    private int id;
    private String names[];
    private Classroom rooms[];
    public Lecturer(int i, String n[], Classroom r[]) { id = i; names = n; rooms = r; }

    public void run() {
        for (int slot = 0; ; slot++) {
            int r = ((id - slot) % names.length + names.length) % names.length; // timetable
            if (r >= rooms.length) continue; // free in this slot
            Assignment1.waitUntil(Assignment1.FIRST_CLASS + (long) slot * Assignment1.CLASS_PERIOD);
            rooms[r].lecturerEnter(names[id]);
            rooms[r].startLecture();
            Assignment1.pause(Assignment1.LECTURE_TIME, Assignment1.LECTURE_TIME + 1); // teaching
            rooms[r].lecturerLeave();
        }
    }
}

class Monitor extends Thread {
    private Classroom rooms[];
    public Monitor(Classroom r[]) { rooms = r; }

    public void run() {
        while (!isInterrupted()) {
            System.out.println("=================================================");
            System.out.println("Room     Lecturer   InClass  Students Visitors");
            for (Classroom r : rooms) System.out.println(r.getStatus());
            try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
        }
    }
}