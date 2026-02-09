from flask import Flask, request, jsonify
import os
import processor

app = Flask(__name__)

@app.route('/detect-bus', methods=['POST'])
def detect_bus():
    if 'image' not in request.files:
        return jsonify({"error": "No image uploaded"}), 400

    file = request.files['image']
    temp_filename = "temp_live.jpg"
    file.save(temp_filename)

    try:
        # Call the new IMAGE processing function
        results, calls = processor.process_single_image(temp_filename)
        
        os.remove(temp_filename)
        return jsonify({
            "status": "success",
            "buses": results,
            "api_calls": calls
        })

    except Exception as e:
        return jsonify({"error": str(e)}), 500

if __name__ == '__main__':
    port = int(os.environ.get("PORT", 8080))
    app.run(host='0.0.0.0', port=port)