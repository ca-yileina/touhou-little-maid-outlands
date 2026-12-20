"""骑乘动画、遮挡换敌及纹理状态的接入检查。"""
from pathlib import Path
import json
main = Path(__file__).resolve().parents[1] / 'src/main'
base = main / 'java/com/github/tartaricacid/touhoulittlemaid'
pose = (base / 'entity/EntityMaid.java').read_text().split('private PlayState poseController', 1)[1]
assert pose.index('maid.isInBed()') < pose.index('RidePose.select(') < pose.index('maid.isSitting()')
clips = json.loads((main / 'resources/assets/touhou_little_maid/animations/maid_common.json').read_text())['animations']
assert {'boat','vehicle$minecraft:player','chair','sit','picnic','gomoku','computer','keyboard','bookshelf'} <= clips.keys()
gl = (base / 'client/MaidRenderState.java').read_text().split('private void restore()', 1)[1]
assert gl.index('setActiveTexture(textureUnit)') < gl.index('bindTexture(textureId)') < gl.index('glTexParameteri(')
task = (base / 'entity/task/AttackTaskExecutor.java').read_text()
assert task.index('shot.waiting()') < task.index('this.drawingBow = true')
assert task.index('shot.obstructed(') < task.index('findClearShot(') < task.index('deferBlockedShot(')
assert 'shot.clear();' in task.split('private void resetPursuit()', 1)[1]
logic = (base / 'entity/ai/MaidCombatLogic.java').read_text()
assert 'candidate == blocked || maid.getDistance(candidate) > shotRange' in logic
assert 'if (!allyInLine(maid, other)) return other;' in logic
print('PASS 骑乘动画资源与优先级、射线换敌、纹理恢复顺序')
