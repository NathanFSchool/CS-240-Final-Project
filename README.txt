MARS Live Diagnostics | CS 240
==============================

This version of MARS 4.5 checks the MIPS assembly in the Edit tab as you type.
It includes a runnable JAR, the Java source changes, and a copy of the class
FizzBuzz example.

Run on Windows 11
-----------------
1. Right-click the ZIP and choose Extract All. Open the extracted folder.
2. Double-click Run-MARS.cmd. You can also open a terminal in this folder
   and run the following command with desktop Java 8 or newer.

       java -jar MARS-Live.jar

3. In MARS, choose File > Open and select examples\FizzBuzz.asm. Under the
   standard MARS settings, the footer will say "Live check · No issues".
   The sample uses pseudo-instructions, so leave extended instructions enabled
   for this demo.

Try the feature
---------------
On line 16, replace the second $t1 with $banana. The edited line should read:

    addi $t1, $banana, 1

Pause briefly. In the standard editor, a red underline appears under $banana.
Hover over the underline or read the message below the editor. MARS reports
line 16, column 15 and explains that the operand is of the wrong type. Click
the message to select the operand. Type $t1 to fix it. The underline clears
and the next check shows "No issues". This works before saving or pressing
Assemble.

To try a different error, change "jal PrintItem" on line 13 to
"jal MissingTarget". The checker reports that the symbol is missing. Change
it back, select Run > Assemble, then Run > Go to run FizzBuzz.

What gets checked
-----------------
The checker uses MARS's own assembler. It recognizes pseudo-instructions,
directives, labels, operands and macros according to the assembly settings.
Errors appear in red. Warnings appear in amber. MARS's optional generic
editor uses a colored background for each marked range. In both editors,
the message list includes the severity, location and explanation.

Each tab uses its current editor text. A 550 ms pause starts a check. MARS
reads included files, exception handlers and any additional files selected
by "Assemble all files in directory" from disk. Save edits in those files
before checking the main file. Save a new file in its project folder to
establish its base directory for relative includes. Messages from other files
show their filename. Clicking a message for the active file selects its text.

The live check covers assembly-time errors. Run the program to observe
runtime exceptions and test whether its output is correct. MARS can stop at
an assembly pass with errors, so fixing one problem can reveal another. The
checker gives a status message if a check takes longer than 15 seconds.

How it works
------------
EditPane installs a diagnostics footer on each edit tab. Its document
listener cancels old results immediately on changes. After the timer fires,
a worker sends the buffer to a separate Java process through standard input.
That process assembles the buffer at the file's original path and returns
structured locations and messages. The GUI process keeps its own simulated
memory, registers and symbol table. A result is displayed only if it still
belongs to the visible editor revision.

Source and rebuild
------------------
src/mars/venus/live/LiveDiagnostics.java   Edit listener, timer and messages
src/mars/venus/live/EditorMarks.java       Underlines, hover text, generic marks
src/mars/venus/live/CheckTask.java         Worker process, cancellation and timeout
src/mars/venus/live/LiveAssembler.java     Assembles the editor snapshot
src/mars/venus/live/Diagnostic.java        Message representation and text range
src/mars/venus/EditPane.java               Adds live diagnostics to the editor
src/mars/MIPSprogram.java                  Allows the checker to supply a source reader

To rebuild after editing the Java files, close the app, open a terminal in
this folder with JDK 17 or 21 installed, and run:

    java Build.java

The build compiles src/ against the supplied upstream/Mars4_5.jar and updates
a copy with the compiled classes and their sources. The result is the runnable
MARS-Live.jar. The full original source is also in upstream/Mars4_5.jar.
MARS was developed by Pete Sanderson and Kenneth Vollmar. MARSlicense.txt
contains the original license.

Repeat the editor test (optional)
---------------------------------
With a JDK, run these commands from the project directory on Windows:

    mkdir test-classes
    javac -encoding UTF-8 -cp MARS-Live.jar -d test-classes tests\mars\venus\live\EditorIntegration.java
    java -Djava.awt.headless=true -cp "test-classes;MARS-Live.jar" mars.venus.live.EditorIntegration examples\FizzBuzz.asm

Append "generic" to the last command to test the generic editor. The test
edits the sample in memory, checks the underline or highlight, selects and
corrects an error, and verifies that an older check cannot bring it back.
It also checks that the sample on disk, a register and a memory word keep
their starting values during live checks.
