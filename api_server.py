"""Run the same production API locally: uvicorn api.index:app --port 8000."""
from api.index import app

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="127.0.0.1", port=8000)
