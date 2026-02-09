import google.generativeai as genai
from PIL import Image
import os
import time
import json
import cv2
import numpy as np
from ultralytics import YOLO 

# Configuration
API_KEY = "AIzaSyAfvPqAU0bSuuCAI7L-YXU5F53OXD4tR5g" 
genai.configure(api_key=API_KEY)
model = genai.GenerativeModel('gemini-2.5-flash-lite')

try:
    yolo_model = YOLO("yolov8n.pt") 
    BUS_CLASS_ID = 5 
except Exception as e:
    print(f"Error loading YOLO: {e}")
    yolo_model = None

# --- API SAVING CACHE ---
# Stores { "bus_number": timestamp }
detection_history = {}
CACHE_DURATION = 20  # Seconds to ignore a bus after it was first seen

def recognize_bus_numbers_from_image_object(img_object):
    prompt = """
    Analyze this image and extract the bus number.
    Return ONLY a JSON array: [{"number": "BUS_NUMBER"}].
    If none, return [].
    """
    try:
        response = model.generate_content([prompt, img_object])
        result_text = response.text.strip()
        # Clean markdown
        if "```json" in result_text:
            result_text = result_text.split("```json")[1].split("```")[0].strip()
        elif "```" in result_text:
            result_text = result_text.split("```")[1].strip()
        
        return json.loads(result_text)
    except:
        return []

def process_single_image(image_path):
    frame_cv2 = cv2.imread(image_path)
    if frame_cv2 is None: return [], 0

    results = yolo_model.predict(frame_cv2, classes=[BUS_CLASS_ID], verbose=False, conf=0.5)
    detected_buses = []
    gemini_calls = 0
    
    current_time = time.time()
    # Global keyword to modify history
    global detection_history
    # Clean old cache entries
    detection_history = {k: v for k, v in detection_history.items() if current_time - v < CACHE_DURATION}

    frame_rgb = cv2.cvtColor(frame_cv2, cv2.COLOR_BGR2RGB)
    original_pil = Image.fromarray(frame_rgb)

    for result in results:
        for box in result.boxes:
            x1, y1, x2, y2 = map(int, box.xyxy[0])
            cropped_bus = original_pil.crop((x1, y1, x2, y2))
            
            # Call Gemini
            gemini_calls += 1
            bus_data = recognize_bus_numbers_from_image_object(cropped_bus)

            if bus_data:
                num = str(bus_data[0].get("number", ""))
                if num:
                    # Check if we saw this number very recently
                    if num not in detection_history:
                        detection_history[num] = current_time
                        detected_buses.append({"number": num})
                    else:
                        print(f"Skipping API result for {num} (Recently detected)")

    return detected_buses, gemini_calls