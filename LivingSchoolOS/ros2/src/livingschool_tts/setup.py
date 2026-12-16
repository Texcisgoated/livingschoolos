from setuptools import setup
setup(name='livingschool_tts',version='0.1.0',packages=['livingschool_tts'],data_files=[('share/ament_index/resource_index/packages',['resource/livingschool_tts']),('share/livingschool_tts',['package.xml'])],install_requires=['setuptools'],entry_points={'console_scripts':['pocket_action=livingschool_tts.pocket_action:main']})
