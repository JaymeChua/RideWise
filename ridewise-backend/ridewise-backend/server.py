from flask import Flask, request, jsonify
import os
import processor
import time

app = Flask(__name__)

# Create a uploads folder if it doesn't exist
UPLOAD_FOLDER = 'temp_uploads'
if not os.path.exists(UPLOAD_FOLDER):
    os.makedirs(UPLOAD_FOLDER)

@app.route('/detect-bus', methods=['POST'])
def detect_bus():
    # 1. Check if the image part is in the request
    if 'image' not in request.files:
        print("Error: No image part in request")
        return jsonify({"error": "No image uploaded"}), 400

    file = request.files['image']
    
    if file.filename == '':
        print("Error: No selected file")
        return jsonify({"error": "No selected file"}), 400

    # 2. Generate a unique filename using timestamp
    # This prevents 'Invalid SOS' errors caused by file access conflicts
    unique_filename = f"scan_{int(time.time() * 1000)}.jpg"
    file_path = os.path.join(UPLOAD_FOLDER, unique_filename)
    
    try:
        # 3. Save the file temporarily
        file.save(file_path)
        print(f"Received image: {unique_filename}")

        # 4. Call the AI processor
        # This returns the detected buses and the count of Gemini API calls
        detected_buses, api_calls = processor.process_single_image(file_path)
        
        # 5. Log results to console for debugging during demo
        print(f"Detection Results: {detected_buses} | API Calls: {api_calls}")

        # 6. Clean up: Remove the temp file immediately after processing
        if os.path.exists(file_path):
            os.remove(file_path)

        # 7. Return the final JSON to the Android App
        return jsonify({
            "status": "success",
            "buses": detected_buses,
            "api_calls": api_calls
        })

    except Exception as e:
        print(f"Server Error: {str(e)}")
        # Ensure cleanup even if the AI processing fails
        if os.path.exists(file_path):
            os.remove(file_path)
        return jsonify({"error": str(e)}), 500

if __name__ == '__main__':
    # Using port 8080 to match your previous setup
    # host='0.0.0.0' allows connections from ngrok/external devices
    print("RideWise Backend Server Starting...")
    app.run(host='0.0.0.0', port=8080, debug=False)