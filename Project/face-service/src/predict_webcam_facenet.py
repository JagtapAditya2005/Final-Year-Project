"""
Real-time webcam inference module using MediaPipe Face Detection + FaceNet (InceptionResnetV1) + SVM.
Maintained for backward-compatible invocation of the FaceNet webcam pipeline.
"""

from src.predict_webcam import (
    main,
    run_facenet_webcam_inference,
    run_webcam_inference,
    verify_facenet_artifacts,
    verify_model_artifacts,
)

if __name__ == "__main__":
    main()
