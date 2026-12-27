"""Optional desktop integration test. Requires a JDK 17+, FFmpeg with libx264, FFprobe, Python 3."""
import json
from pathlib import Path
import subprocess
import tempfile

project = Path(__file__).resolve().parents[1]
base = project / 'app/src/main/java/com/videorouter/local'
with tempfile.TemporaryDirectory() as tmp:
    def run(*args):
        return subprocess.check_output(list(map(str, args)), cwd=tmp, text=True)
    run('javac','-d',tmp,*(base / f'{name}.java' for name in ('TouchChannel','Finger','LiveFeed','Mp4','LocalServer','StreamPlan','RateControl')),
        project / 'tests/StreamCheck.java', project / 'tests/PlanCheck.java', project / 'tests/ControlCheck.java')
    print(run('java','-cp',tmp,'com.videorouter.local.ControlCheck'))
    print(run('java','-cp',tmp,'com.videorouter.local.PlanCheck'))
    clips=[('720x1280',30,3),('1280x720',30,3),('1080x2400',120,1),('1920x1080',144,1),('3840x2160',60,1)]
    for dim,fps,seconds in clips:
        run('ffmpeg','-v','error','-f','lavfi','-i',f'testsrc2=size={dim}:rate={fps}:duration={seconds}',
            '-c:v','libx264','-preset','ultrafast','-profile:v','baseline','-x264-params',
            f'keyint={fps}:aud=1:scenecut=0','-f','h264',dim+'.264')
    run('ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:sample_rate=48000:duration=4',
        '-ac','2','-c:a','aac','-b:a','128k','-f','adts','test.aac')
    print(run('java','-cp',tmp,'com.videorouter.local.StreamCheck',project/'app/src/main/assets/receiver.html'))
    def digest(name, kind):
        frames = ['-frames:a',str(int(48000*seconds/1024))] if kind=='a' else []
        # Raw .264 input has no container timestamps. Keep all frames in both decodes.
        raw = ['-r',str(fps)] if name.endswith('.264') else []
        preserve = ['-fps_mode','passthrough'] if kind=='v' else []
        return run('ffmpeg','-v','error','-xerror',*raw,'-i',name,'-map','0:'+kind,*frames,*preserve,'-f','hash','-hash','sha256','-')
    for dim,fps,seconds in clips:
        for sound in ([True,False] if fps==30 else [True]):
            path=dim+('-av.mp4' if sound else '-v.mp4')
            streams=json.loads(run('ffprobe','-v','error','-count_packets','-show_streams','-of','json',path))['streams']
            assert len(streams)==1+int(sound)
            assert int(streams[0]['nb_read_packets'])==fps*seconds and streams[0]['codec_name']=='h264'
            assert abs(float(streams[0]['duration'])-seconds)<0.001
            assert streams[0]['avg_frame_rate']==f'{fps}/1'
            assert digest(path,'v')==digest(dim+'.264','v')
            if sound:
                assert streams[1]['codec_name']=='aac' and abs(float(streams[1]['duration'])-seconds)<0.03
                assert digest(path,'a')==digest('test.aac','a')
            print('PASS',path,fps,'fps',flush=True)
