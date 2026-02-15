import google.generativeai as genai
from PIL import Image
import os
import time
from PIL import Image
from io import BytesIO
import json
from dotenv import load_dotenv
# Configuration

load_dotenv()
API_KEY = os.getenv("GEMINI_API_KEY")  # Get from https://aistudio.google.com/app/apikey
genai.configure(api_key=API_KEY)
import cv2
import numpy as np
# NEW: Import YOLO model
from ultralytics import YOLO 

# Initialize the Gemini Model
model = genai.GenerativeModel('gemini-2.5-flash-lite')

# --- 1. Bus Detection (Using YOLO) ---
# Load a pre-trained YOLO model and set bus class ID
try:
    # Use the 'track' method for persistent object IDs
    yolo_model = YOLO("yolov8n.pt") 
    BUS_CLASS_ID = 5 # COCO dataset class ID for 'bus'
except Exception as e:
    print(f"Warning: Failed to load YOLO model. Bus detection will be skipped. {e}")
    yolo_model = None

# --- 2. Gemini Recognition Function ---
gemini_api_call_count = 0
def recognize_bus_numbers_from_image_object(img_object):
    """
    Recognize bus numbers from a PIL Image object by calling the Gemini API.
    
    Returns: dict with 'bus_numbers' (list of objects), 'processing_time', 'status'.
    """
    global gemini_api_call_count
    
    # Increment the counter immediately before the call attempt
    gemini_api_call_count += 1
    start_time = time.time()
    
    try:
        img = img_object
        
        prompt = """
        Analyze this image and extract ALL bus numbers visible.
        Return the result as a **JSON array of objects**: 
        [{"number": "BUS_NUMBER", "position": "APPROXIMATE_POSITION"}].
        If you cannot clearly read any bus numbers, respond with: [].
        Return ONLY the JSON array, nothing else.
        """
        
        response = model.generate_content([prompt, img])
        result_text = response.text.strip()
        
        # Parse the JSON response (robust parsing)
        try:
            if result_text.startswith('```'):
                result_text = result_text.split('```')[1]
                if result_text.startswith('json'):
                    result_text = result_text[4:]
                result_text = result_text.strip()
            
            bus_numbers = json.loads(result_text)
            
            if not isinstance(bus_numbers, list):
                # Handle cases where model returns a single object instead of an array
                if isinstance(bus_numbers, dict):
                    bus_numbers = [bus_numbers]
                else:
                    bus_numbers = []
                
        except json.JSONDecodeError:
            bus_numbers = [] # JSON decoding failed, treat as unreadable
        
        end_time = time.time()
        processing_time = end_time - start_time
        
        return {
            'bus_numbers': bus_numbers,
            'count': len(bus_numbers),
            'processing_time': round(processing_time, 3),
            'status': 'success',
            'gemini_calls': gemini_api_call_count
        }
        
    except Exception as e:
        end_time = time.time()
        return {
            'bus_numbers': [], 
            'count': 0, 
            'processing_time': round(end_time - start_time, 3), 
            'status': 'error', 
            'gemini_calls': gemini_api_call_count,
            'error_message': str(e)
        }


# --- 3. Video Processing Function (Optimized with Tracking) ---
def process_single_image(image_path):
    """
    Processes a SINGLE image file.
    1. Detects buses using YOLO.
    2. Crops them.
    3. Sends to Gemini.
    """
    frame_cv2 = cv2.imread(image_path)
    if frame_cv2 is None:
        return [], 0

    results = yolo_model.predict(frame_cv2, classes=[BUS_CLASS_ID], verbose=False)
    detected_buses = []
    gemini_calls = 0
    
    # Convert entire frame to PIL for cropping
    frame_rgb = cv2.cvtColor(frame_cv2, cv2.COLOR_BGR2RGB)
    original_pil = Image.fromarray(frame_rgb)

    for result in results:
        for box in result.boxes:
            # Get coordinates
            x1, y1, x2, y2 = map(int, box.xyxy[0])
            
            # Crop
            cropped_bus = original_pil.crop((x1, y1, x2, y2))
            
            # Call Gemini
            bus_num = recognize_bus_numbers_from_image_object(cropped_bus)
            gemini_calls += 1

            if bus_num not in ["N/A", "Error", "Unreadable"]:
                detected_buses.append({
                    "number": bus_num,
                    "bbox": [x1, y1, x2, y2]
                })

    return detected_buses, gemini_calls