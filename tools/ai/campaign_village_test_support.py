"""Portable JDK/dependency discovery for the two village production-class harnesses."""
from pathlib import Path
import argparse
import os
import shutil


def java_environment(dependencies):
    parser = argparse.ArgumentParser()
    parser.add_argument('--classpath', default=os.environ.get('VILLAGE_TEST_CLASSPATH'),
                        help='Gson/Brigadier or fastutil jars; also VILLAGE_TEST_CLASSPATH')
    args = parser.parse_args()
    if os.environ.get('JAVA_HOME'):
        jdk = Path(os.environ['JAVA_HOME'])
    elif shutil.which('javac'):
        jdk = Path(shutil.which('javac')).resolve().parents[1]
    else:
        raise SystemExit('需要 JDK 17：设置 JAVA_HOME 或将 javac/java 加入 PATH。')
    cp = args.classpath
    if not cp:
        cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home()/'.gradle'))/'caches/modules-2/files-2.1'
        jars = []
        for group, artifact in dependencies:
            candidates = sorted((cache/group/artifact).glob('**/*.jar'))
            candidates = [p for p in candidates if not p.name.endswith(('-sources.jar', '-javadoc.jar'))]
            if not candidates:
                raise SystemExit(f'缺少 {group}:{artifact}。先运行项目 Gradle 依赖解析，或用 --classpath / VILLAGE_TEST_CLASSPATH 指定依赖 jar。')
            jars.append(str(candidates[-1]))
        cp = os.pathsep.join(jars)
    return jdk, cp
