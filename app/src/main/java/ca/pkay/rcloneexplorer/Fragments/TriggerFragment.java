package ca.pkay.rcloneexplorer.Fragments;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import ca.pkay.rcloneexplorer.Database.DatabaseHandler;
import ca.pkay.rcloneexplorer.Items.Trigger;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.RecyclerViewAdapters.TriggerRecyclerViewAdapter;
import ca.pkay.rcloneexplorer.Services.TriggerService;
import ca.pkay.rcloneexplorer.Activities.TaskActivity;
import ca.pkay.rcloneexplorer.Activities.TriggerActivity;

public class TriggerFragment extends Fragment {

    private View fragmentView;
    private DatabaseHandler dbHandler;
    private TriggerRecyclerViewAdapter recyclerViewAdapter;
    private boolean doTasksExist = false;


    public TriggerFragment() {
        // Required empty public constructor
    }

    public static TriggerFragment newInstance() {
        return new TriggerFragment();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ((FragmentActivity) getContext()).setTitle(R.string.trigger);
        setHasOptionsMenu(false);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {

        View view = inflater.inflate(R.layout.fragment_trigger, container, false);
        fragmentView = view;

        populateTriggerList(fragmentView);
        updateVisibilities(fragmentView);

        Intent newTriggerIntent = new Intent(view.getContext(), TriggerActivity.class);
        view.findViewById(R.id.newTrigger).setOnClickListener(v -> {
            startActivity(newTriggerIntent);
        });
        view.findViewById(R.id.newTrigger_empty).setOnClickListener(v -> {
            startActivity(newTriggerIntent);
        });

        view.findViewById(R.id.task_activity_button).setOnClickListener(v -> {
            Fragment fragment = new TasksFragment();
            FragmentManager fm = ((FragmentActivity) requireContext()).getSupportFragmentManager();
            FragmentTransaction transaction = fm.beginTransaction();
            transaction.replace(R.id.flFragment, fragment);
            transaction.commit();

            Intent intent = new Intent(view.getContext(), TaskActivity.class);
            startActivity(intent);
        });
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        populateTriggerList(fragmentView);
        updateVisibilities(fragmentView);
    }

    private void updateVisibilities(View view){
        if (view == null) {
            return;
        }
        if(dbHandler == null){
            dbHandler = new DatabaseHandler(view.getContext());
        }

        doTasksExist = false;

        view.findViewById(R.id.layout_empty).setVisibility(View.GONE);
        view.findViewById(R.id.layout_error).setVisibility(View.GONE);
        view.findViewById(R.id.layout_triggerlist).setVisibility(View.GONE);

        //First check tasks:
        if(dbHandler.getAllTasks().size() > 0 ){
            doTasksExist = true;
        } else {
            view.findViewById(R.id.layout_error).setVisibility(View.VISIBLE);
            //disable all trigger when no tasks are available.
            TriggerService triggerService = new TriggerService(view.getContext());
            for(Trigger trigger : dbHandler.getAllTrigger()){
                triggerService.cancelTrigger(trigger.getId());
            }
        }

        if(doTasksExist) {
            updateTriggerListVisibility(view);
        }

    }

    private void updateTriggerListVisibility(View view) {
        if (view == null || !doTasksExist) {
            return;
        }
        boolean isEmpty = recyclerViewAdapter != null
                ? recyclerViewAdapter.getItemCount() == 0
                : dbHandler.getAllTrigger().isEmpty();
        if (isEmpty) {
            view.findViewById(R.id.layout_empty).setVisibility(View.VISIBLE);
            view.findViewById(R.id.layout_triggerlist).setVisibility(View.GONE);
        } else {
            view.findViewById(R.id.layout_empty).setVisibility(View.GONE);
            view.findViewById(R.id.layout_triggerlist).setVisibility(View.VISIBLE);
        }
    }

    private void populateTriggerList(View v){
        Context c = v.getContext();
        if(dbHandler == null){
            dbHandler = new DatabaseHandler(c);
        }

        RecyclerView recyclerView =  v.findViewById(R.id.trigger_list);
        recyclerView.setLayoutManager(new LinearLayoutManager(c));

        recyclerViewAdapter = new TriggerRecyclerViewAdapter(dbHandler.getAllTrigger(), c);
        recyclerView.setAdapter(recyclerViewAdapter);
        recyclerViewAdapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                updateTriggerListVisibility(fragmentView);
            }

            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                updateTriggerListVisibility(fragmentView);
            }

            @Override
            public void onItemRangeRemoved(int positionStart, int itemCount) {
                updateTriggerListVisibility(fragmentView);
            }
        });
    }
}
