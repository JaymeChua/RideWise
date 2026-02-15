# RideWise: AI-Powered Transit Assistant for the Visually Impaired

RideWise is an end-to-end assistance tool designed to help visually impaired and low-vision commuters independently identify and board the correct bus. By integrating real-time **LTA DataMall** arrival timings with a **Hybrid AI Vision System**, the application bridges the information gap that currently forces commuters to rely on physical signs or external help from passersby.

* * * * *

🚀 Unique Value Proposition
---------------------------

-   **Independent Mobility:** Eliminates the need for manual signaling or relying on the assistance of strangers.

-   **Contextual Triggering:** Unlike standard camera apps, RideWise only prompts the user to scan when a bus is confirmed to be arriving via GPS data, saving battery and reducing user effort.

-   **Hybrid AI Vision:** Leverages **YOLOv8** for high-speed object detection and **Gemini 2.5 Flash** for high-reasoning accuracy, solving the trade-off between API rate limits and identification precision.

* * * * *

🛠 Key Processes & Architecture
-------------------------------

1.  **Data Retrieval:** Fetches live arrival data from the **LTA DataMall API** to monitor bus statuses.

2.  **Contextual Notification:** When a bus status updates to "Arriving," the app triggers a notification for the user to begin a camera scan.

3.  **Hybrid AI Scanning:** **YOLOv8:** Scans the live feed to detect optical characters on moving vehicles.

    -   **Gemini:** Once a potential bus is detected, the frame is sent to the Gemini API for high-accuracy verification of the bus number and its spatial position.

4.  **Spatial Audio Feedback:** The system uses **Text-to-Speech (TTS)** to provide directional approach info (e.g., "Bus 147 left").

* * * * *

📈 Key Findings & Evaluation
----------------------------

-   **Accuracy:** The OCR model achieves a 70% success rate at 5-10 meters, while Gemini identifies bus numbers and positions with 75% reliability.

-   **Latency:** The entire pipeline---from detection to audio feedback---is optimized to roughly 10 seconds, providing ample time for boarding.

-   **Inclusive UI:** Designed with **TalkBack** compatibility and a simplified interface to prevent information overload for visually impaired users.

* * * * *

💻 Installation & Setup
-----------------------

### **Prerequisites**

-   **Android Studio:** Jellyfish or newer.

-   **Python:** 3.9+ installed on your local machine.

-   **Ngrok:** For tunneling the local backend to the mobile device.

-   **API Keys.** You will need a Gemini API Key and an LTA DataMall API Key.

### **1\. Clone the Repository**

Bash

```
git clone https://github.com/JaymeChua/RideWise.git
cd RideWise

```

### **2\. Backend Setup**

#### A. Get your Gemini Api Key
Go to the Google AI Studio.
https://aistudio.google.com/
Sign in with your Google Account.
Click on "Get API key" in the sidebar and create a new key.

#### B. Configure Environment Variables
Navigate to the backend directory
Locate the file named .env in the root of the ridewise-backend folder.
Add your key to the file:

Bash
```
GEMINI_API_KEY=insert_your_gemini_api_key_here
```

#### C. Run the Server
install dependencies:

Bash

```
cd ridewise-backend
pip install -r requirements.txt
python server.py
```

*The server will start running on `http://localhost:8080`.*

### **3\. Tunneling with Ngrok**

Open a new terminal and start Ngrok to expose your local server:

Bash

```
ngrok http 8080

```

*Copy the generated `Forwarding` URL (e.g., `https://xxxx.ngrok-free.app`).*

### **4\. Frontend Setup (Android)**

#### A. Set the Ngrok URL
Open the project in **Android Studio**.
Open BusDetectorActivity.kt
Locate the SERVER_URL variable at the top of the class.
Paste your Ngrok URL, ensuring it has /detect-bus at the end:

Kotlin
```
private val SERVER_URL = "https://xxxx.ngrok-free.app/detect-bus"
```

#### B. Get and Set LTA DataMall API Key
Go to LTA DataMall. 
https://datamall.lta.gov.sg/content/datamall/en/request-for-api.html
Request an API key by providing your email and project details.
Once received, locate your `local.properties` file (or `Constants.kt`)
Add the key

Properties
```
LTA_DATAMALL_API_KEY="your_lta_datamall_api_key_here"
```

#### C. Build and Run
Connect an Android device (physical device recommended for camera testing).
Click **Run → Run 'app'**.

* * * * *

👥 Stakeholders
---------------

-   **Primary Users:** Individuals with visual impairments or low vision.

-   **Consulting Partner:** **Dialogue in the Dark**, providing essential feedback on UX and TalkBack optimization.

* * * * *

📝 Conclusion
-------------

RideWise demonstrates that a **cloud-based AI architecture** is a feasible approach for real-time navigation assistance. By offloading heavy processing to the cloud, the app maintains high accuracy on standard mobile hardware, effectively making public transportation more accessible for everyone.
