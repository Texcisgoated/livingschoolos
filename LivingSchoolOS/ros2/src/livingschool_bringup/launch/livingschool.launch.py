from launch import LaunchDescription
from launch_ros.actions import Node

def generate_launch_description():
    return LaunchDescription([
        Node(package='livingschool_interaction', executable='coordinator', name='livingschool_interaction', output='screen')
    ])
