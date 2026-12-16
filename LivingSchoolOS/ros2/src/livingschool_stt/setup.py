from setuptools import setup
setup(name='livingschool_stt',version='0.1.0',packages=['livingschool_stt'],data_files=[('share/ament_index/resource_index/packages',['resource/livingschool_stt']),('share/livingschool_stt',['package.xml'])],install_requires=['setuptools'],entry_points={'console_scripts':['transcribe_action=livingschool_stt.transcribe_action:main']})
