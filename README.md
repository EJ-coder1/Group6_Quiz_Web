# Group 6 Quiz Web

A Java web application for teachers and students. Open it in Apache NetBeans as a Maven project, or run the included executable JAR with Java 17 or 21. Java handles accounts, permissions, quiz data, timers and scoring. HTML/CSS provides the responsive browser interface, with a small JavaScript file for autosave and the visible timer.

## Start on Windows

1. Extract this folder.
2. Double-click **Start-Quiz.cmd**, or run `java -jar Group6_Quiz_Web.jar`.
3. Open the one-time **administrator setup link** printed in the console. Choose your name, email and password.
4. After setup, use **http://localhost:8080** to sign in. Keep the server running while using the app.

The setup token is generated afresh at startup and works only while the user database is empty. There are no preset accounts or passwords. If port 8080 is occupied, set the PORT environment variable to another port before starting.

In NetBeans, open the folder containing pom.xml and run app.Server. Maven uses Java 17-compatible source. Its first build may require Internet access to download plugins. The supplied JAR and JDK-only build scripts work without Maven downloads.

## What you can do

| Role | Access |
| --- | --- |
| Administrator | Manage all quizzes, create teacher accounts, view all completed results and export CSV |
| Teacher | Create and manage their own quizzes, publish or unpublish them, view their own quiz results and export CSV |
| Student | Register, take published quizzes, resume an active attempt, and see their own results |

Teachers can set a title, description, time limit of 1–180 minutes, passing percentage, and up to 100 questions. Multiple-choice questions have four options. True/False questions have two. Each question can have 1–100 points. Questions can be edited or removed while a quiz is unpublished.

Each student has one attempt per quiz. Answers save when selections change. Reloading restores saved choices. Time is enforced on the Java server, including when a browser is closed. At the deadline the server grades the saved answers. Changes made after the deadline are excluded. Existing attempts retain their original question list and passing threshold if the teacher edits the quiz.

This version uses one shared classroom. Published quizzes are visible to all registered students. Teacher accounts are created by the administrator. Email addresses serve as sign-in identifiers. Password recovery by email and class enrollment groups are future extensions.

## GitHub

Upload this folder's **contents** to the repository root, including the .github directory. The repository root should contain pom.xml, Dockerfile, src and build.sh.

The supplied GitHub Actions workflow builds the JAR and runs the integration suite on pushes and pull requests. The completed workflow provides a downloadable **Group6-Quiz-Web** artifact. Download it from the run's Artifacts section. The workflow has read-only repository permissions.

The .gitignore excludes runtime data, credentials, build output and JAR files. Distribute the JAR with a GitHub release or the workflow artifact. Keep the data folder out of your repository.

## Host it at a public URL

Use a Java or Docker web host with HTTPS and durable disk storage. The Dockerfile is included and builds the app from Java source.

For a Render Docker web service connected to your GitHub repository:

1. Select the repository as a new Web Service and use the Docker runtime.
2. Attach a persistent disk at /app/data. Ensure UID 10001 can write to that directory. Select a hosting plan that supports persistent disks.
3. Set HOST to 0.0.0.0, DATA_DIR to /app/data, and PUBLIC_URL to the service's actual HTTPS URL. The app reads the host-provided PORT.
4. Use /health as the health-check path.
5. Deploy. In the service logs, obtain the one-time setup URL. Replace its localhost origin with your public HTTPS origin, keeping the /setup?token=… portion.
6. Create the administrator, then share the ordinary public URL with students.

Use one running instance per data directory. The app locks its storage to prevent two processes from writing simultaneously. A mounted persistent disk is essential because the host's temporary filesystem can be replaced on redeployment. Back up quiz-data.bin while the server is stopped. Restoring that file restores accounts, questions, saved answers and scores. Sessions expire after eight hours and are cleared on restart.

PUBLIC_URL beginning with https:// enables Secure cookies and the HSTS response header. Terminate HTTPS at the hosting provider's reverse proxy. The application binds to localhost by default for local development.

Hosting documentation checked during development:
- [Render Docker](https://render.com/docs/docker)
- [Render web services](https://render.com/docs/web-services)
- [Persistent disks](https://render.com/docs/disks)
- [GitHub workflow artifacts](https://docs.github.com/en/actions/tutorials/store-and-share-data)

A hosting account and repository destination still need to be selected to publish a public URL. The included Docker configuration has been prepared for deployment; a hosted deployment has not been verified.

## Build and test

Windows PowerShell, from this folder:

```powershell
.\build.ps1
.\verify.ps1
```

Linux or macOS:

```sh
sh build.sh
sh verify.sh
```

Or build with `mvn package`, then run `java -jar target/Group6_Quiz_Web.jar`.

The integration suite is a standalone Java program, invoked by verify.ps1 or verify.sh. Run that script for application verification. It starts an isolated HTTP server and temporary database, then tests normal form routes and permission failures.

## Architecture and changes from the PowerPoint

The Answerable interface and abstract Question hierarchy still provide polymorphic answer checking. MultipleChoiceQuestion and TrueOrFalseQuestion retain the original grading fixes. The scoring strategy classes remain available for the OOP coursework.

The Swing GUI has been replaced with server-rendered browser pages in app.Views. app.Server routes requests and checks permissions, app.Auth hashes passwords and manages session data, and app.Database writes atomic storage snapshots. Model questions implement Serializable for persisted attempts. Added role accounts, teacher-owned quizzes, publication state, persistent attempt snapshots, configurable timers and pass thresholds, CSV export, autosave, and password changes.

Storage uses a private local Java data file with a deserialization allowlist. Runtime data is kept outside the static assets and never served as a download. Only style.css and app.js are served as public resource files. Save operations are synchronized and rollback the in-memory state if a write fails. This implementation is sized for a small classroom and one server process. A larger deployment would need a database-backed storage implementation and load testing.

Passwords use PBKDF2-HMAC-SHA256 with random salts and 600,000 iterations. State-changing forms require session CSRF tokens. Sessions rotate after sign-in and use HttpOnly and SameSite cookies. Output is HTML-escaped and CSV formula prefixes are escaped. Authorization is checked on the server for every protected route.

## Verification on Windows

The JDK 21 build targets Java 17. The HTTP integration suite passed role restrictions, CSRF rejection, publishing validation, answer autosave and restoration, original-question snapshots, weighted scores, repeated submission, deadline handling, CSV export, and database reload checks. The sign-in page was inspected in Microsoft Edge.

The Maven build in this agent session was blocked by an unavailable cached resources plugin. The JDK build scripts and executable JAR were used for local compilation and testing. Docker and the hosted GitHub workflow require validation on their target platforms.
