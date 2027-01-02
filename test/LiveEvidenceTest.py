"""Exercise the live analysis code without game files or a running JVM."""
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"tools/live"))
from autosaves import save_frames
from fps import extract, summarize
from progression import measure
from workers import records


class Evidence(unittest.TestCase):
    def setUp(self):
        folder=tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root=Path(folder.name)
        self.label="r7-test"
        self.data=self.root/self.label
        self.data.mkdir()
        self.log=self.data/"trial.log"

    def test_coverage(self):
        self.log.write_text(
            "TRIAL 1000 frame=1 paused=true time=1 hyper=true x=0 y=0\n"
            "TRIAL 4000 frame=2 paused=false time=2 hyper=true x=0 y=0\n"
            "TRIAL 7000 frame=3 paused=false time=3 hyper=true x=3 y=4\n"
            "TRIAL 10000 frame=4 paused=false time=3 hyper=true x=3 y=4\n"
            "TRIAL 16000 frame=5 paused=false time=4 hyper=true x=8 y=4\n"
            "TRIAL 17000 frame=6 paused=false elapsed=1 ships=25\n"
            "TRIAL 19000 frame=7 paused=false elapsed=3 ships=15\n"
            "TRIAL 19200 end CombatState frames=8\n",encoding="utf-8")
        row=measure(self.log)
        self.assertEqual(row[1:6],[18,5,3,6,7])
        self.assertEqual(row[7],25)
        self.assertEqual(row[10],5)

    def test_autosave_alignment(self):
        self.log.write_text("TRIAL 1000 starting CampaignState\nTRIAL 3001 restored Continue\n"
                            "TRIAL 3050 end CampaignState frames=4\n",encoding="utf-8")
        (self.data/"frames.csv").write_text("end_ns,interval_ns,cpu_ns\n100000000,100000000,0\n"
            "2000000000,1900000000,1500000000\n2050000000,50000000,0\n",encoding="utf-8")
        path=self.data/"stdout.txt"
        start="1200 [main] INFO game.CampaignGameManager - Saving to PRIVATE\n"
        end="2900 [main] INFO game.CampaignGameManager - Finished saving\n"
        path.write_text(start+end,encoding="utf-8")
        self.assertEqual(save_frames(path,self.data),[[self.label,1,1200,2900,1700,2,1900,1500,True]])
        for invalid in [start,end,start+start+end,start.replace("1200","1099")+end]:
            path.write_text(invalid,encoding="utf-8")
            with self.assertRaises(ValueError):save_frames(path,self.data)

    def test_invalid_samples(self):
        for sample in ["frame=1 paused=false elapsed=2","frame=2 paused=false elapsed=NaN",
                       "frame=2 paused=true elapsed=2","frame=2 paused=false elapsed=1"]:
            with self.subTest(sample=sample),self.assertRaises(ValueError):
                self.log.write_text("TRIAL 10 frame=1 paused=false elapsed=1\nTRIAL 501 "+sample+
                                    "\nTRIAL 503 end CombatState frames=3\n",encoding="utf-8")
                measure(self.log)

    def test_lows_use_slowest_durations(self):
        row=summarize([10_000_000]*990+[20_000_000]*9+[100_000_000],6_000_000_000)
        self.assertEqual(row[:4],[1000,round(1000/10.18,3),round(1000/28,3),10])
        self.assertEqual(row[5:],[10,10,100,6,10,1])

    def test_long_run(self):
        self.log.write_text("TRIAL 0 starting CampaignState\nTRIAL 610000 end CampaignState frames=6101\n",encoding="utf-8")
        path=self.data/"frames.csv"
        header="end_ns,interval_ns,cpu_ns\n"
        rows="".join(f"{i*100000000},100000000,2000000\n" for i in range(1,6101))
        path.write_text(header+rows,encoding="utf-8")
        result=extract(self.root,self.label,0,610)
        self.assertEqual(len(result),11)
        self.assertEqual(result[0][3:5],[6099,10])
        self.assertEqual(result[-1][1:4],[540,600,600])
        for invalid in [rows.replace("200000000,","200000002,",1),rows.splitlines(True)[0]]:
            path.write_text(header+invalid,encoding="utf-8")
            with self.assertRaises(ValueError):extract(self.root,self.label,0,610)

    def test_advanced_forecasts(self):
        folder=self.data.rename(self.root/"r8-test")
        (folder/"trial.log").write_text("TRIAL 9000 end CampaignState frames=400\n",encoding="utf-8")
        template=("[Parallel Sector] Fleet schedule scheduled=10 claimed={}\n"
                  "[Parallel Sector] Fleet search submitted=12 hits=70 late=20 stale=10 checked=70 mismatches=0\n"
                  "[Parallel Sector] Weather calls=12 cells=1500 validated=12\n"
                  "[Parallel Sector] Weather lookahead issued=6 hits=8 cells=900 stale=1 late=2 workerNs=21\n")
        log=folder/"agent.log"
        log.write_text(template.format(9),encoding="utf-8")
        fleet,weather=records(self.root,"r8-test")
        self.assertEqual(fleet[10],70)
        self.assertEqual(fleet[15:17],[10,9])
        self.assertEqual(weather[-2:],[12,60])
        log.write_text(template.format(11),encoding="utf-8")
        with self.assertRaises(ValueError):list(records(self.root,"r8-test"))

    def test_grid_checks_include_sweeps_once(self):
        self.log.write_text("TRIAL 5000 end CombatState frames=100\n",encoding="utf-8")
        template=("[Parallel Sector] Combat batches issued=1 hits=8 queries=5 removals=3 late=0 checked={} mismatches=0\n"
                  "[Parallel Sector] Sweep batches=1 hits=4 late=0\n")
        (self.data/"agent.log").write_text(template.format(12),encoding="utf-8")
        self.assertEqual(len(list(records(self.root,self.label))),2)
        (self.data/"agent.log").write_text(template.format(8),encoding="utf-8")
        with self.assertRaises(ValueError):list(records(self.root,self.label))


if __name__=="__main__":
    unittest.main()
